import {createServiceClient} from '@/lib/supabase/service';
import {verifiedReceipt,verificationKeys} from '@/lib/supabase/study-rewards';
export const runtime='nodejs';
export const dynamic='force-dynamic';
const reply=(status:number)=>new Response(null,{status,headers:{'Cache-Control':'no-store'}});
export async function GET(req:Request){
  if(process.env.STUDY_ADMOB_SSV_ENABLED!=='true')return reply(404);
  const unit=process.env.STUDY_ADMOB_REWARDED_UNIT;
  if(!unit||!/^\d+$/.test(unit))return reply(503);
  const query=new URL(req.url).search.slice(1);
  if(!query.includes('&signature=')||query.length>8192)return reply(400);
  try{
    const r=verifiedReceipt(query,await verificationKeys(),unit);
    if(!r)return reply(403);
    const db=createServiceClient() as any;
    const {data:p,error}=await db.from('profiles').select('role,subscription_tier').eq('id',r.user_id).maybeSingle();
    if(error)return reply(503);
    if(p?.role!=='teacher'||p.subscription_tier!=='FREE')return reply(200);
    const result=await db.from('study_paper_receipts').upsert(r,{onConflict:'transaction_id',ignoreDuplicates:true});
    return reply(result.error?503:200);
  }catch{return reply(503);}
}
