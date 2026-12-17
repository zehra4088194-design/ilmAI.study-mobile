import { authenticateMobile, mobileJson } from '@/lib/supabase/mobile-context';
import { getCreditBalances } from '@/lib/wallet/balance';
import { shouldUseWallet } from '@/lib/wallet/charge';
export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

export async function GET(request: Request) {
  try {
    const ctx = await authenticateMobile(request);
    if (!ctx) return mobileJson({ error: 'Login required' }, 401);
    if (!(await shouldUseWallet(ctx.user.id))) return mobileJson({ available: null });
    // Deliberately read-only: do not initialize wallets or grant credits to existing users.
    const balances = await getCreditBalances(ctx.user.id);
    return mobileJson(balances ? { available: balances.available, frozen: balances.frozen } : { available: null });
  } catch {
    return mobileJson({ error: 'Shared wallet unavailable' }, 503);
  }
}
