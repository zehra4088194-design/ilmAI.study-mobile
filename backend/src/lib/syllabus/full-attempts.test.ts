// @vitest-environment node
import { beforeEach,describe,expect,it,vi } from 'vitest';
import type {SyllabusQuestion} from './policy';
const f=vi.hoisted(()=>({enabled:true,teacher:false,book:{id:'current',subject_id:'subject',grade_level:'GRADE_10',title:'Current',board:'BISE_LHR'},profile:{grade_level:'GRADE_10',board:'BISE_LHR'} as {grade_level:string|null;board:string|null;early_learning_class?:string;education_level?:string},allowed:['included','excluded'],questions:[] as any[],nodes:[] as any[],stored:null as any,inserted:null as any,filters:[] as any[]}));
vi.mock('./legacy-access',()=>({legacyQuestionAccessAllowed:async()=>f.enabled}));
vi.mock('@/lib/teacher/authorization',()=>({isTeacherAuthorized:async()=>f.teacher}));
vi.mock('@/lib/tests/student-chapter-scope',async importOriginal=>({...await importOriginal<typeof import('@/lib/tests/student-chapter-scope')>(),readStudentChapterScope:async()=>({chapters:f.allowed.map(id=>({id}))})}));
vi.mock('@/lib/tests/chapter-question-bank',()=>({fullSyllabusQuestionPool:async (_subject:string,_grade:string,_book:string,ids?:string[])=>({nodes:f.nodes,questions:f.questions.filter(q=>!ids||ids.includes(q.node_id))}),fullChapterCatalog:async()=>({nodes:f.nodes,availability:{}})}));
vi.mock('@/lib/resources/server',()=>({getProtectedResource:vi.fn()}));
vi.mock('./server',()=>({selectableSyllabusBooks:async()=>[f.book],syllabusDb:()=>({from:(table:string)=>{
 if(table!=='smart_syllabus_attempts')throw Error('Unexpected table '+table);
 return {insert(x:any){f.inserted=x;return this},select(){return this},eq(...args:any[]){f.filters.push(args);return this},is(...args:any[]){f.filters.push(args);return this},single:async()=>({data:{id:'attempt'}}),maybeSingle:async()=>({data:f.stored})};
}})}));
import { createFullAttempt, fullAvailability, fullLearnerPool, fullSyllabusBooks, loadFullAttempt } from './full-attempts';
import { loadApprovedAttempt } from './attempts';
const auth=()=>({from:()=>({select(){return this},eq(){return this},maybeSingle:async()=>({data:f.profile})})}) as any;
const q=(id:string,node:string,text='Question?'):SyllabusQuestion=>({id,node_id:node,question_type:'mcq',question_text:text,options:['A','B','C','D'],correct_index:1,model_answer:'',explanation:'Verified answer',marks:1,difficulty:'MEDIUM'});
beforeEach(()=>{f.enabled=true;f.teacher=false;f.profile={grade_level:'GRADE_10',board:'BISE_LHR'};f.allowed=['included','excluded'];f.nodes=['included','excluded','old'].map(id=>({id}));f.questions=[q('one','included'),q('two','excluded','Another?'),q('old','old','Old question?')];f.stored=null;f.inserted=null;f.filters=[];});
describe('full syllabus protected attempts',()=>{
 it('uses the real profile class, excludes old edition chapters, includes ALP-excluded current chapters',async()=>{
  const result=await fullLearnerPool(auth(),'u','current');expect(result.nodes.map(n=>n.id)).toEqual(['included','excluded']);expect(result.questions.map(q=>q.id)).toEqual(['one','two']);
  await expect(fullLearnerPool(auth(),'u','current',['old'])).rejects.toThrow('current chapters');
  f.profile.grade_level='GRADE_9';await expect(fullLearnerPool(auth(),'u','current')).rejects.toThrow('current textbook');
 });
 it('does not turn the catalog teacher flag into authority and fails closed when Full disabled',async()=>{
  await expect(fullSyllabusBooks(auth(),'u',true)).rejects.toThrow('Teacher access');
  f.teacher=true;expect(await fullSyllabusBooks(auth(),'u',true)).toEqual([f.book]);
  f.enabled=false;await expect(fullSyllabusBooks(auth(),'u',true)).rejects.toThrow('disabled');
 });
 it('does not force a real younger learner or university account into a high-school grade',async()=>{
  f.profile={grade_level:null,board:null,early_learning_class:'KG'};expect(await fullSyllabusBooks(auth(),'u',false)).toEqual([]);
  f.profile={grade_level:'GRADE_10',board:null,education_level:'university'};expect(await fullSyllabusBooks(auth(),'u',false)).toEqual([]);
 });
 it('counts each normalized question identity once per chapter',()=>{
  expect(fullAvailability([q('1','included','Same question?'),q('2','included','same question'),q('3','excluded','Same question?')])).toEqual({included:{mcq:1,short:0,long:0,numerical:0},excluded:{mcq:1,short:0,long:0,numerical:0}});
 });
 it('keeps source answers private, stores explicit full scope and validates the same snapshot on resume',async()=>{
  const response=await createFullAttempt('u','current',[f.questions[0],f.questions[1]]);
  expect(response.scope).toBe('full');expect(response.questions[0]).not.toHaveProperty('correct_index');expect(response.questions[0]).not.toHaveProperty('explanation');
  expect(f.inserted.question_snapshot.every((q:any)=>q.question_scope==='full')).toBe(true);
  f.stored={...f.inserted,id:'attempt'};expect((await loadFullAttempt(auth(),'u','attempt')).questions.map(q=>q.id)).toEqual(['one','two']);
  expect(f.filters).toContainEqual(['user_id','u']);expect(f.filters).toContainEqual(['submitted_at',null]);
  await expect(loadApprovedAttempt('u','attempt')).rejects.toThrow('Choose Full syllabus');
  f.questions[0]={...f.questions[0],correct_index:2};await expect(loadFullAttempt(auth(),'u','attempt')).rejects.toThrow('source changed');
 });
 it('invalidates missing/revoked rows, changed current scope, access flag and Smart snapshots',async()=>{
  await createFullAttempt('u','current',[f.questions[0]]);f.stored={...f.inserted,id:'attempt'};
  f.questions=[];await expect(loadFullAttempt(auth(),'u','attempt')).rejects.toThrow('source changed');
  f.questions=[q('one','included')];f.allowed=[];await expect(loadFullAttempt(auth(),'u','attempt')).rejects.toThrow('current chapters');
  f.allowed=['included'];f.enabled=false;await expect(loadFullAttempt(auth(),'u','attempt')).rejects.toThrow('disabled');
  f.enabled=true;delete f.stored.question_snapshot[0].question_scope;await expect(loadFullAttempt(auth(),'u','attempt')).rejects.toThrow('Full test unavailable');
 });
});
