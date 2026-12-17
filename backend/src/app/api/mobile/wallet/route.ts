import { authenticateMobile, mobileJson } from '@/lib/supabase/mobile-context';
import { getCreditBalances } from '@/lib/wallet/balance';
import { shouldUseWallet } from '@/lib/wallet/charge';
import { publicDb, walletDb } from '@/lib/wallet/client';
import { isTeacherAuthorized } from '@/lib/teacher/authorization';

export const runtime='nodejs';
export const dynamic='force-dynamic';
export async function GET(request: Request) {
  try {
    const ctx=await authenticateMobile(request);
    if (!ctx || ctx.user.is_anonymous || request.headers.has("cookie")) return mobileJson({error:'Login required'},401);
    const id=ctx.user.id;
    const shared=await shouldUseWallet(id);
    const start=Date.now();
    const balance=shared?await getCreditBalances(id):null;
    const snapshot={id, available: balance?.available ?? null, frozen:balance?.frozen ?? true};
    // The high-frequency balance path is read only. Never create a wallet here.
    if (!new URL(request.url).searchParams.has('verify')) return mobileJson(snapshot);
    const [profile, teacher]=await Promise.all([
      ctx.client.from('profiles').select('role,subscription_tier,subscription_expires_at,sponsored_institution_name').eq('id',id).single(),
      isTeacherAuthorized(ctx.client,id)
    ]);
    const p=profile.data;
    const tier=profile.error?null:p?.subscription_tier ?? null;
    const flags={...snapshot,tier,teacher,adEligible:false,adVerifiedAt:null};
    if (!balance || balance.frozen || balance.planId!==null || balance.planBalance!==0 ||
        balance.planReserved!==0 || balance.periodStart!==null || balance.periodEnd!==null ||
        !p || tier!=='FREE' || p.subscription_expires_at!==null || p.sponsored_institution_name!==null ||
        !['student','teacher'].includes(String(p.role)) || !ctx.user.email || ctx.user.is_anonymous) return mobileJson(flags);
    const signal=AbortSignal.timeout(2000);
    const [subs,pay]=await Promise.all([
      publicDb().from('subscriptions').select('user_id').eq('user_id',id).limit(1).abortSignal(signal),
      walletDb().from('payments').select('user_id').eq('user_id',id).limit(1).abortSignal(signal)
    ]);
    // Initial rollout conservatively excludes any historical or unresolved billing rows.
    if (subs.error || pay.error || subs.data?.length!==0 || pay.data?.length!==0 ||
        Date.now()-start>=10000) return mobileJson(flags);
    return mobileJson({...flags,adEligible:true,adVerifiedAt:start});
  } catch {return mobileJson({error:'Balance unavailable'},503);}
}
