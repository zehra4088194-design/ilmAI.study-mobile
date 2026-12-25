import 'server-only';
import { syllabusDb } from './server';
import { getProtectedResource } from '@/lib/resources/server';
import type { SyllabusQuestion } from './policy';
// The whole immutable question/answer snapshot stays in the service-only DB.
// Client responses intentionally exclude the answer and source answer references.
export function snapshot(q:SyllabusQuestion){return {id:q.id,node_id:q.node_id,question_type:q.question_type,question_text:q.question_text,options:q.options,correct_index:q.correct_index,model_answer:q.model_answer,explanation:q.explanation,marks:q.marks,difficulty:q.difficulty};}
export function publicQuestions(questions:SyllabusQuestion[]){return questions.map(({id,question_type,question_text,options,marks})=>({id,question_type,question_text,options,marks}));}
export async function createApprovedAttempt(userId:string,bookId:string,questions:SyllabusQuestion[],resourceId?:string){
 if(!questions.length)throw Error('No approved questions');
 const {data,error}=await syllabusDb().from('smart_syllabus_attempts').insert({user_id:userId,book_id:bookId,question_ids:questions.map(q=>q.id),question_snapshot:questions.map(snapshot),source_resource_id:resourceId??null}).select('id').single();
 if(error||!data)throw Error('Unable to save approved test');return {attemptId:data.id,questions:publicQuestions(questions)};
}
export async function loadApprovedAttempt(userId:string,id:string){
 const db=syllabusDb();const {data:a,error}=await db.from('smart_syllabus_attempts').select('*').eq('id',id).eq('user_id',userId).is('submitted_at',null).maybeSingle();
 if(error||!a||!Array.isArray(a.question_snapshot)||!Array.isArray(a.question_ids)||!a.question_ids.length)throw Error('Attempt unavailable; start a new test');
 if(a.question_snapshot.some((q:any)=>q.question_scope==='full'))throw Error('Choose Full syllabus to resume this test');
 if(a.source_resource_id){const resource=await getProtectedResource(userId,'library',a.source_resource_id,'light');if(!resource||resource.tier==='FREE')throw Error('Resource access is no longer available');}
 // Re-read the current approved view. When the source resource is remapped or a
 // node is skipped, the exact old attempt cannot be started or submitted again.
 let query=db.from(a.source_resource_id?'smart_syllabus_resource_questions':'smart_syllabus_active_questions').select('id,node_id,question_type,question_text,options,correct_index,model_answer,explanation,marks,difficulty').eq('book_id',a.book_id).in('id',a.question_ids);
 if(a.source_resource_id)query=query.eq('resource_id',a.source_resource_id);
 const {data,error:qe}=await query;if(qe||!data||data.length!==a.question_ids.length)throw Error('Syllabus changed; skipped questions require a new test');
 const byId=new Map<string,SyllabusQuestion>(data.map((q:SyllabusQuestion)=>[q.id,q]));
 const questions:SyllabusQuestion[]=a.question_ids.map((qid:string)=>byId.get(qid)!);
 const old=new Map<string,SyllabusQuestion>(a.question_snapshot.map((q:SyllabusQuestion)=>[q.id,q]));
 if(questions.some(q=>!q||!old.has(q.id)||JSON.stringify(snapshot(q))!==JSON.stringify(snapshot(old.get(q.id)!))))throw Error('Question content changed; start a new test');
 return {attempt:a,questions};
}
