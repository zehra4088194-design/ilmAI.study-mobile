import 'server-only';
import type { SupabaseClient } from '@supabase/supabase-js';
import { syllabusDb, selectableSyllabusBooks, type SelectableSyllabusBook } from './server';
import { legacyQuestionAccessAllowed } from './legacy-access';
import { fullSyllabusQuestionPool, fullChapterCatalog } from '@/lib/tests/chapter-question-bank';
import { readStudentChapterScope, StudentChapterScopeError } from '@/lib/tests/student-chapter-scope';
import { questionTypes, type SyllabusQuestion, type ChapterCounts } from './policy';
import { questionIdentity } from '@/lib/tests/question-identity';
import { publicQuestions, snapshot } from './attempts';
import { isTeacherAuthorized } from '@/lib/teacher/authorization';
import type { Database } from '@/lib/supabase/database.types';

type AuthClient=SupabaseClient<Database>;
export async function fullSyllabusBooks(auth:AuthClient,userId:string,teacher:boolean){
 if(!await legacyQuestionAccessAllowed())throw Error('Full syllabus question bank is disabled');
 if(teacher){if(!await isTeacherAuthorized(auth,userId))throw new StudentChapterScopeError('Teacher access required',403);return selectableSyllabusBooks();}
 const {data:p,error}=await auth.from('profiles').select('grade_level,board,early_learning_class,education_level').eq('id',userId).maybeSingle();
 if(error)throw new StudentChapterScopeError('Unable to verify your study profile',503);
 // A valid younger learner or university account is not missing a high-school grade.
 // It has no mapped Full textbook in this selector; never ask it to invent Grade 9.
 if(p?.education_level==='university'||(!p?.grade_level&&p?.early_learning_class))return [];
 if(!p?.grade_level||!p.board)throw new StudentChapterScopeError('Select your class and board in Profile Settings first',400);
 return (await selectableSyllabusBooks()).filter(b=>b.grade_level===p.grade_level);
}
async function currentBook(bookId:string,books:SelectableSyllabusBook[]){
 const book=books.find(b=>b.id===bookId);if(!book)throw Error('Choose a current textbook for your class');return book;
}
/** The current edition and actual learner profile are both authoritative. */
export async function fullLearnerPool(auth:AuthClient,userId:string,bookId:string,chapterIds?:string[]){
 const book=await currentBook(bookId,await fullSyllabusBooks(auth,userId,false));
 const {data:p,error}=await auth.from('profiles').select('grade_level,board').eq('id',userId).maybeSingle();
 if(error||!p||p.grade_level!==book.grade_level)throw Error('Your class changed; choose a current textbook');
 const scope=await readStudentChapterScope(book.subject_id,p);
 const allowed=new Set(scope.chapters.map(c=>c.id));
 if(chapterIds&&chapterIds.some(id=>!allowed.has(id)))throw Error('Choose current chapters in your class and board');
 const {nodes,questions}=await fullSyllabusQuestionPool(book.subject_id,book.grade_level,book.id,chapterIds);
 return {book,nodes:nodes.filter(n=>allowed.has(n.id)),questions:questions.filter(q=>allowed.has(q.node_id))};
}
export function fullAvailability(questions:SyllabusQuestion[]):Record<string,ChapterCounts>{
 const identities=new Map<string,Map<string,Set<string>>>();
 for(const q of questions){
  const key=questionIdentity(q.question_text,q.question_type==='mcq'?q.options:undefined);if(!key)continue;
  let chapter=identities.get(q.node_id);if(!chapter){chapter=new Map();identities.set(q.node_id,chapter);}
  let type=chapter.get(q.question_type);if(!type){type=new Set();chapter.set(q.question_type,type);}type.add(key);
 }
 const result:Record<string,ChapterCounts>={};for(const [id,types] of identities){result[id]={mcq:0,short:0,long:0,numerical:0};for(const type of questionTypes)result[id][type]=types.get(type)?.size??0;}return result;
}
export async function fullSyllabusCatalog(auth:AuthClient,userId:string,bookId:string,teacher:boolean){
 if(teacher){const book=await currentBook(bookId,await fullSyllabusBooks(auth,userId,true));return fullChapterCatalog(book.subject_id,book.grade_level,book.id);}
 const {nodes,questions}=await fullLearnerPool(auth,userId,bookId);return {nodes,availability:fullAvailability(questions)};
}
const fullSnapshot=(q:SyllabusQuestion)=>({...snapshot(q),question_scope:'full' as const});
export async function createFullAttempt(userId:string,bookId:string,questions:SyllabusQuestion[]){
 if(!questions.length||!await legacyQuestionAccessAllowed())throw Error('Full syllabus not available');
 const {data,error}=await syllabusDb().from('smart_syllabus_attempts').insert({user_id:userId,book_id:bookId,question_ids:questions.map(q=>q.id),question_snapshot:questions.map(fullSnapshot),source_resource_id:null}).select('id').single();
 if(error||!data)throw Error('Unable to save full test');return {attemptId:data.id,scope:'full',questions:publicQuestions(questions)};
}
/** Never consider a Full attempt approved Smart content. A source change, retired
 * textbook, changed profile, revoked flag, or unverified/duplicate row invalidates it. */
export async function loadFullAttempt(auth:AuthClient,userId:string,id:string){
 if(!await legacyQuestionAccessAllowed())throw Error('Full syllabus question bank is disabled');
 const {data:a,error}=await syllabusDb().from('smart_syllabus_attempts').select('*').eq('id',id).eq('user_id',userId).is('submitted_at',null).maybeSingle();
 if(error||!a||a.source_resource_id||!Array.isArray(a.question_snapshot)||!Array.isArray(a.question_ids)||!a.question_ids.length||a.question_ids.length!==a.question_snapshot.length||a.question_snapshot.some((q:any)=>q.question_scope!=='full'))throw Error('Full test unavailable; start a new test');
 const chapters=[...new Set<string>(a.question_snapshot.map((q:SyllabusQuestion)=>q.node_id))];
 const {questions:pool}=await fullLearnerPool(auth,userId,a.book_id,chapters);
 const fresh=new Map(pool.map(q=>[q.id,q])),previous=new Map<string,SyllabusQuestion>(a.question_snapshot.map((q:SyllabusQuestion)=>[q.id,q]));
 const questions:SyllabusQuestion[]=a.question_ids.map((qid:string)=>fresh.get(qid)!);
 if(new Set(a.question_ids).size!==a.question_ids.length||questions.some(q=>!q||!previous.has(q.id)||JSON.stringify(fullSnapshot(q))!==JSON.stringify(fullSnapshot(previous.get(q.id)!))))throw Error('Full test source changed; start a new test');
 return {attempt:a,questions};
}
