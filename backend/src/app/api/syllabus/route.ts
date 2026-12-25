import { NextRequest,NextResponse } from 'next/server';
import {z} from 'zod';
import {createClient} from '@/lib/supabase/server';
import {checkQuizLimit} from '@/lib/rate-limit';
import type {SubscriptionTier} from '@/types';
import {smartSyllabusEnabled,questionTypes,selectSyllabusQuestions} from '@/lib/syllabus/policy';
import {legacyQuestionAccessAllowed} from '@/lib/syllabus/legacy-access';
import {StudentChapterScopeError} from '@/lib/tests/student-chapter-scope';
import {createApprovedAttempt,loadApprovedAttempt,publicQuestions} from '@/lib/syllabus/attempts';
import {createFullAttempt,fullLearnerPool,fullSyllabusBooks,fullSyllabusCatalog,loadFullAttempt} from '@/lib/syllabus/full-attempts';
import {syllabusDb,readAll,generateSyllabusTest,orderedSyllabusTree,syllabusChapterPool,chapterAvailability,selectableSyllabusBooks} from '@/lib/syllabus/server';
const bad=(error:string,status=400)=>NextResponse.json({error},{status});
const countsSchema=z.object({mcq:z.number().int().min(0).max(50),short:z.number().int().min(0).max(30),long:z.number().int().min(0).max(20),numerical:z.number().int().min(0).max(20).default(0)});
const scopeSchema=z.enum(['smart','full']).default('smart');
export async function GET(req:NextRequest){
 const auth=await createClient();const {data:{user}}=await auth.auth.getUser();if(!user)return bad('Login required',401);
 try{
  const params=req.nextUrl.searchParams;
  if(params.get('scope')==='modes')return NextResponse.json({smartAllowed:smartSyllabusEnabled(),fullAllowed:await legacyQuestionAccessAllowed()},{headers:{'Cache-Control':'private, no-store'}});
  const scope=scopeSchema.parse(params.get('scope')??undefined),full=scope==='full';
  if(full?!await legacyQuestionAccessAllowed():!smartSyllabusEnabled())return bad(full?'Full syllabus question bank is disabled':'Smart Syllabus is not active yet',full?409:503);
  const db=syllabusDb(),attemptId=params.get('attemptId');
  if(attemptId){
   const id=z.string().uuid().parse(attemptId);
   const {attempt,questions}=full?await loadFullAttempt(auth,user.id,id):await loadApprovedAttempt(user.id,id);
   return NextResponse.json({attemptId:attempt.id,bookId:attempt.book_id,scope,questions:publicQuestions(questions)});
  }
  const id=params.get('bookId'),teacher=params.get('teacher')==='1';
  const [rawBooks,subjects]=await Promise.all([
   full?fullSyllabusBooks(auth,user.id,teacher):params.get('chaptersOnly')==='1'?selectableSyllabusBooks():readAll<{id:string;title:string;grade_level:string;board:string;subject_id:string}>(()=>db.from('smart_syllabus_books').select('id,title,grade_level,board,subject_id').order('title').order('id')),
   readAll<{id:string;name:string}>(()=>db.from('subjects').select('id,name').order('id')),
  ]);
  const names=new Map(subjects.map(s=>[s.id,s.name]));const books=rawBooks.map(b=>({...b,subject_name:names.get(b.subject_id)||b.title}));
  const bookId=id?z.string().uuid().parse(id):null;if(bookId&&!books.some(b=>b.id===bookId))return bad('Subject unavailable',404);
  if(full){const catalog=bookId?await fullSyllabusCatalog(auth,user.id,bookId,teacher):{nodes:[],availability:{}};return NextResponse.json({books,scope,...catalog});}
  const [nodes,availability]=bookId?await Promise.all([
   readAll(()=>{let q=db.from('smart_syllabus_tree').select('id,parent_id,path_key,title,number,sort_order,depth,effective_enabled').is('retired_at',null).eq('book_id',bookId);if(params.get('chaptersOnly')==='1')q=q.is('parent_id',null);return q.order('path_key');}),chapterAvailability(bookId),
  ]):[[],{}];
  return NextResponse.json({books,nodes:orderedSyllabusTree(nodes as any[]),availability,scope});
 }catch(e){if(e instanceof StudentChapterScopeError)return bad(e.message,e.status);return req.nextUrl.searchParams.get('scope')==='full'||req.nextUrl.searchParams.has('attemptId')?bad(e instanceof Error?e.message:'Test unavailable; start a new test',409):bad('Unable to load syllabus',503);}
}
export async function POST(req:NextRequest){
 const auth=await createClient();const {data:{user}}=await auth.auth.getUser();if(!user)return bad('Login required',401);const db=syllabusDb();
 try{
  const body=await req.json();const scope=scopeSchema.parse(body.scope),full=scope==='full';
  if(full?!await legacyQuestionAccessAllowed():!smartSyllabusEnabled())return bad(full?'Full syllabus question bank is disabled':'Smart Syllabus is not active yet',full?409:503);
  if(body.action==='submit'){
   const id=z.string().uuid().parse(body.attemptId);
   const {attempt:a,questions:qs}=full?await loadFullAttempt(auth,user.id,id):await loadApprovedAttempt(user.id,id);
   const answers=z.record(z.string(),z.union([z.number().int(),z.string().max(20000)])).parse(body.answers??{});
   const details=qs.map(q=>({id:q.id,correct:q.question_type==='mcq'?answers[q.id]===q.correct_index:null,correctIndex:q.correct_index,modelAnswer:q.model_answer,explanation:q.explanation,marks:q.marks}));
   const result={details,score:details.filter(d=>d.correct===true).reduce((n,d)=>n+d.marks,0),total:qs.filter(q=>q.question_type==='mcq').reduce((n,q)=>n+q.marks,0)};
   const {data:updated,error:ue}=await db.from('smart_syllabus_attempts').update({submitted_at:new Date().toISOString(),result}).eq('id',a.id).eq('user_id',user.id).is('submitted_at',null).select('id').maybeSingle();
   if(ue||!updated)return bad('Attempt already submitted',409);return NextResponse.json({result});
  }
  const counts=countsSchema.parse(body.counts);if(!questionTypes.some(t=>counts[t]>0))return bad('Select at least one question type');
  const bookId=z.string().uuid().parse(body.bookId),nodeId=body.nodeId?z.string().uuid().parse(body.nodeId):null;
  const chapterIds=body.chapterIds===undefined?null:z.array(z.string().uuid()).min(1).max(100).parse(body.chapterIds);
  if(chapterIds&&nodeId)return bad('Choose chapters or a legacy topic, not both');
  if(full&&(!chapterIds||nodeId))return bad('Select one or more current full textbook chapters');
  const {selected,shortages}=full
   ?selectSyllabusQuestions((await fullLearnerPool(auth,user.id,bookId,chapterIds!)).questions,counts)
   :chapterIds?selectSyllabusQuestions(await syllabusChapterPool(bookId,chapterIds),counts):await generateSyllabusTest(bookId,nodeId,counts);
  if(Object.keys(shortages).length)return NextResponse.json({error:full?'Not enough verified questions for these chapters. Reduce counts or choose more chapters.':'Not enough approved questions; disabled topics are skipped.',shortages},{status:409});
  const {data:p,error}=await auth.from('profiles').select('subscription_tier').eq('id',user.id).single();
  if(error||!p)return bad('Could not verify your test limit',503);
  if(!(await checkQuizLimit(user.id,(p.subscription_tier||'FREE') as SubscriptionTier)).success)return bad('Daily test limit reached',429);
  return NextResponse.json(full?await createFullAttempt(user.id,bookId,selected):await createApprovedAttempt(user.id,bookId,selected));
 }catch(e){return e instanceof StudentChapterScopeError?bad(e.message,e.status):bad(e instanceof Error?e.message:'Unable to generate test',409);}
}
