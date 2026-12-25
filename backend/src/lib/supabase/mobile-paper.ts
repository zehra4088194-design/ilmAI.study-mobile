import 'server-only';
import {NextRequest} from 'next/server';
import {z} from 'zod';
import {mobileJson,currentMobileClient} from './mobile-context';
import {createServiceClient} from './service';
import {isTeacherAuthorized} from '@/lib/teacher/authorization';
import {smartSyllabusEnabled} from '@/lib/syllabus/policy';
import {legacyQuestionAccessAllowed} from '@/lib/syllabus/legacy-access';
import {POST as generate} from '@/app/api/teacher/tests/generate/route';

const paperBase=z.object({
  subjectId:z.string().uuid(),
  gradeLevel:z.string().min(1).max(30),board:z.string().max(80),title:z.string().max(120),institutionName:z.string().max(100),
  timeAllowed:z.number().int().min(1).max(240),mcqCount:z.number().int().min(0).max(50),
  shortCount:z.number().int().min(0).max(30),longCount:z.number().int().min(0).max(20),numericalCount:z.number().int().min(0).max(20)
});
const paper=z.union([
  paperBase.extend({syllabusBookId:z.string().uuid(),syllabusChapterIds:z.array(z.string().uuid()).min(1).max(100)}).strict(),
  paperBase.extend({fullBookId:z.string().uuid(),fullChapterIds:z.array(z.string().uuid()).min(1).max(100)}).strict(),
]).refine(d=>d.mcqCount+d.shortCount+d.longCount+d.numericalCount>0);

export async function generateMobilePaper(request:NextRequest) {
  const input=paper.safeParse(await request.json());
  if(!input.success)return mobileJson({error:'Check the chapter selection and counts.'},400);
  if('fullBookId' in input.data?!await legacyQuestionAccessAllowed():!smartSyllabusEnabled())return mobileJson({error:'Selected syllabus unavailable'},409);
  const client=currentMobileClient();
  if(!client)return mobileJson({error:'Login required'},401);
  const {data:{user}}=await client.auth.getUser();
  if(!user||!await isTeacherAuthorized(client,user.id))return mobileJson({error:'Teacher access required'},403);
  const {data:p,error}=await client.from('profiles').select('subscription_tier,role').eq('id',user.id).single();
  if(error||!p||!['FREE','PRO','ELITE'].includes(String(p.subscription_tier)))return mobileJson({error:'Please refresh your plan.'},409);
  const free=p.subscription_tier==='FREE';
  let claim:string|null=null;
  const db=createServiceClient() as any;
  if(free){
    if(process.env.STUDY_ADMOB_SSV_ENABLED!=='true'||p.role!=='teacher')return mobileJson({error:'Verified rewards are unavailable.'},402);
    const result=await db.rpc('study_reserve_paper_rewards',{p_user:user.id});
    if(result.error||typeof result.data!=='string')return mobileJson({error:'Two verified rewards required. Please retry after verification.'},402);
    claim=result.data;
  }
  let saved=false;
  try{
    const response=await generate(new NextRequest(request.url,{method:'POST',headers:{'Content-Type':'application/json'},
      body:JSON.stringify({...input.data,adAcknowledged:!!claim})}));
    saved=response.ok;
    return response;
  }finally{
    if(claim)await db.rpc('study_finish_paper_rewards',{p_user:user.id,p_claim:claim,p_used:saved});
  }
}
