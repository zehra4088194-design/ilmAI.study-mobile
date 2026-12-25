// @vitest-environment node
import { beforeEach,describe,expect,it,vi } from 'vitest';
import {NextRequest} from 'next/server';
const f=vi.hoisted(()=>({smart:true,full:true,auth:true,limit:true,pool:[] as any[],checked:vi.fn(),createFull:vi.fn(),createSmart:vi.fn(),loadFull:vi.fn(),loadSmart:vi.fn(),updated:vi.fn()}));
vi.mock('@/lib/supabase/server',()=>({createClient:async()=>({auth:{getUser:async()=>({data:{user:f.auth?{id:'u'}:null}})},from:()=>({select(){return this},eq(){return this},single:async()=>({data:{subscription_tier:'FREE'}})})})}));
vi.mock('@/lib/rate-limit',()=>({checkQuizLimit:async(...args:any[])=>{f.checked(...args);return {success:f.limit}}}));
vi.mock('@/lib/syllabus/legacy-access',()=>({legacyQuestionAccessAllowed:async()=>f.full}));
vi.mock('@/lib/syllabus/policy',async importOriginal=>({...await importOriginal<typeof import('@/lib/syllabus/policy')>(),smartSyllabusEnabled:()=>f.smart}));
vi.mock('@/lib/syllabus/attempts',()=>({createApprovedAttempt:f.createSmart,loadApprovedAttempt:f.loadSmart,publicQuestions:(rows:any[])=>rows.map(({id,question_text,question_type,marks,options})=>({id,question_text,question_type,marks,options}))}));
vi.mock('@/lib/syllabus/full-attempts',()=>({createFullAttempt:f.createFull,loadFullAttempt:f.loadFull,fullLearnerPool:async()=>({questions:f.pool}),fullSyllabusBooks:async()=>[],fullSyllabusCatalog:async()=>({nodes:[],availability:{}})}));
vi.mock('@/lib/syllabus/server',()=>({syllabusDb:()=>({from:()=>({update(x:any){f.updated(x);return this},eq(){return this},is(){return this},select(){return this},maybeSingle:async()=>({data:{id:'attempt'}})})}),readAll:async()=>[],generateSyllabusTest:async()=>({selected:f.pool,shortages:{}}),syllabusChapterPool:async()=>f.pool,orderedSyllabusTree:(x:any)=>x,chapterAvailability:async()=>({}),selectableSyllabusBooks:async()=>[]}));
import {GET,POST} from './route';
const book='11111111-1111-4111-8111-111111111111',ch='22222222-2222-4222-8222-222222222222',attempt='33333333-3333-4333-8333-333333333333';
const request=(body:any)=>POST(new NextRequest('https://study.invalid/api/syllabus',{method:'POST',body:JSON.stringify(body)}));
const counts={mcq:1,short:0,long:0,numerical:0};
beforeEach(()=>{vi.clearAllMocks();f.smart=true;f.full=true;f.auth=true;f.limit=true;f.pool=[{id:'q',node_id:ch,question_type:'mcq',question_text:'One?',options:['1','2','3','4'],correct_index:1,marks:1,model_answer:'',explanation:'Key',difficulty:'MEDIUM'}];f.createFull.mockResolvedValue({attemptId:attempt,scope:'full',questions:[{id:'q'}]});f.createSmart.mockResolvedValue({attemptId:attempt,questions:[{id:'q'}]});f.loadFull.mockResolvedValue({attempt:{id:attempt,book_id:book},questions:f.pool});f.loadSmart.mockResolvedValue({attempt:{id:attempt,book_id:book},questions:f.pool});});
describe('shared native/web explicit full scope',()=>{
 it('discovers only server-authorized modes, allows Full independently of Smart',async()=>{
  f.smart=false;const modes=await GET(new NextRequest('https://study.invalid/api/syllabus?scope=modes'));expect(await modes.json()).toEqual({smartAllowed:false,fullAllowed:true});
  expect((await request({scope:'full',bookId:book,chapterIds:[ch],counts})).status).toBe(200);expect(f.createFull).toHaveBeenCalled();expect(f.createSmart).not.toHaveBeenCalled();expect(f.checked).toHaveBeenCalledTimes(1);
 });
 it('does not change grandfathered Smart endpoint/default and rejects disabled Full',async()=>{
  f.full=false;expect((await request({scope:'full',bookId:book,chapterIds:[ch],counts})).status).toBe(409);expect(f.checked).not.toHaveBeenCalled();
  expect((await request({bookId:book,chapterIds:[ch],counts})).status).toBe(200);expect(f.createSmart).toHaveBeenCalled();
 });
 it('rejects mixed chapter/node scope and real shortages without consuming test limits',async()=>{
  expect((await request({scope:'full',bookId:book,chapterIds:[ch],nodeId:ch,counts})).status).toBe(400);
  expect((await request({scope:'full',bookId:book,chapterIds:[ch],counts:{...counts,mcq:2}})).status).toBe(409);expect(f.checked).not.toHaveBeenCalled();
  f.limit=false;expect((await request({scope:'full',bookId:book,chapterIds:[ch],counts})).status).toBe(429);expect(f.createFull).not.toHaveBeenCalled();
 });
 it('resumes without answers and reveals the checked key only after authenticated submission',async()=>{
  const resume=await GET(new NextRequest('https://study.invalid/api/syllabus?scope=full&attemptId='+attempt));const data=await resume.json();expect(data.scope).toBe('full');expect(data.questions[0]).not.toHaveProperty('correct_index');
  const result=await request({scope:'full',action:'submit',attemptId:attempt,answers:{q:1}});expect((await result.json()).result).toMatchObject({score:1,total:1,details:[{correct:true,correctIndex:1}]});expect(f.updated).toHaveBeenCalledOnce();
  f.auth=false;expect((await request({scope:'full',bookId:book,chapterIds:[ch],counts})).status).toBe(401);
 });
});
