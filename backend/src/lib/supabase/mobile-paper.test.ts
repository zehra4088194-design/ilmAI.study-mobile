// @vitest-environment node
import {beforeEach,describe,expect,it,vi} from 'vitest';
import {NextRequest} from 'next/server';
const f=vi.hoisted(()=>({smart:true,full:true,teacher:true,tier:'FREE',role:'teacher',reserve:'claim' as string|null,rpc:vi.fn(),generate:vi.fn()}));
vi.mock('@/lib/syllabus/policy',()=>({smartSyllabusEnabled:()=>f.smart}));
vi.mock('@/lib/syllabus/legacy-access',()=>({legacyQuestionAccessAllowed:async()=>f.full}));
vi.mock('@/lib/teacher/authorization',()=>({isTeacherAuthorized:async()=>f.teacher}));
vi.mock('./mobile-context',()=>({mobileJson:(data:unknown,status=200)=>Response.json(data,{status}),currentMobileClient:()=>({auth:{getUser:async()=>({data:{user:{id:'u'}}})},from:()=>({select(){return this},eq(){return this},single:async()=>({data:{subscription_tier:f.tier,role:f.role}})})})}));
vi.mock('./service',()=>({createServiceClient:()=>({rpc:f.rpc})}));
vi.mock('@/app/api/teacher/tests/generate/route',()=>({POST:f.generate}));
import {generateMobilePaper} from './mobile-paper';
const book='11111111-1111-4111-8111-111111111111',ch='22222222-2222-4222-8222-222222222222';
const full={subjectId:book,fullBookId:book,fullChapterIds:[ch],gradeLevel:'GRADE_10',board:'BISE_LHR',title:'Test',institutionName:'',timeAllowed:45,mcqCount:1,shortCount:0,longCount:0,numericalCount:0};
const request=(body:any)=>generateMobilePaper(new NextRequest('https://study.invalid/api/mobile/action/generate',{method:'POST',body:JSON.stringify(body)}));
beforeEach(()=>{vi.clearAllMocks();f.smart=true;f.full=true;f.teacher=true;f.tier='FREE';f.role='teacher';f.reserve='claim';vi.stubEnv('STUDY_ADMOB_SSV_ENABLED','true');f.rpc.mockImplementation(async(fn:string)=>({data:fn==='study_reserve_paper_rewards'?f.reserve:null,error:null}));f.generate.mockResolvedValue(Response.json({data:{id:'paper'}}));});
describe('native full paper reward and moderation policy',()=>{
 it('paid teacher uses the same full generator without consuming ad rewards',async()=>{f.tier='PRO';f.smart=false;expect((await request(full)).status).toBe(200);expect(f.rpc).not.toHaveBeenCalled();const body=await f.generate.mock.calls[0][0].json();expect(body).toMatchObject({fullBookId:book,fullChapterIds:[ch],adAcknowledged:false});expect(body).not.toHaveProperty('syllabusBookId');});
 it('free teacher requires two server-verified rewards and finalizes only if saved',async()=>{f.reserve=null;expect((await request(full)).status).toBe(402);expect(f.generate).not.toHaveBeenCalled();f.reserve='claim';expect((await request(full)).status).toBe(200);expect(f.rpc).toHaveBeenCalledWith('study_finish_paper_rewards',{p_user:'u',p_claim:'claim',p_used:true});f.generate.mockResolvedValue(Response.json({error:'Shortage'},{status:409}));expect((await request(full)).status).toBe(409);expect(f.rpc).toHaveBeenCalledWith('study_finish_paper_rewards',{p_user:'u',p_claim:'claim',p_used:false});});
 it('rejects scope mixing, disabled bank and nonteachers before claiming rewards',async()=>{expect((await request({...full,syllabusBookId:book,syllabusChapterIds:[ch]})).status).toBe(400);f.full=false;expect((await request(full)).status).toBe(409);f.full=true;f.teacher=false;expect((await request(full)).status).toBe(403);expect(f.rpc).not.toHaveBeenCalled();});
 it('keeps Smart teacher scope independent',async()=>{f.full=false;f.tier='ELITE';const {fullBookId,fullChapterIds,...base}=full;expect((await request({...base,syllabusBookId:fullBookId,syllabusChapterIds:fullChapterIds})).status).toBe(200);});
});
