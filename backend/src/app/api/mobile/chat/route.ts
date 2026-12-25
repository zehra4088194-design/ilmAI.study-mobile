import { NextRequest } from 'next/server';
import { POST as studyChat } from '@/app/api/ai/chat/route';
import { authenticateMobile, inMobileContext, mobileJson } from '@/lib/supabase/mobile-context';
import { resolveMembershipRedirect } from '@/lib/auth/resolveMembershipRedirect';
import { getStudentCompletionState } from '@/lib/supabase/student-profile-completion';
export const runtime = 'nodejs';
export const maxDuration = 90;
export const dynamic = 'force-dynamic';

export async function POST(request: NextRequest) {
  try {
    const ctx = await authenticateMobile(request);
    if (!ctx || ctx.user.is_anonymous || request.headers.has("cookie")) return mobileJson({ error: 'Login required' }, 401);
    const setup = await getStudentCompletionState(ctx.client, ctx.user.id);
    if (setup.status !== 'complete') return mobileJson({
      status: setup.status === 'required' ? 'profile_completion_required' : 'profile_setup_unavailable',
      error: setup.status === 'required' ? 'Complete your class and gender first.' : 'Could not load your Study profile. Try again.',
    }, setup.status === 'required' ? 403 : 503);
    const { data: profile, error } = await ctx.client.from('profiles')
      .select('role,is_profile_complete,ai_onboarding_complete,education_level,sponsored_institution_name,board,grade_level')
      .eq('id', ctx.user.id).single();
    const membership = await resolveMembershipRedirect(ctx.client, ctx.user.id, '/ai-tutor');
    if (error || profile?.role !== 'student' || !profile.is_profile_complete ||
        !profile.ai_onboarding_complete || !profile.board || !profile.grade_level ||
        profile.education_level === 'university' || profile.sponsored_institution_name || membership.institutionType) {
      return mobileJson({ error: 'AI Tutor requires a completed independent school or college student profile. Other accounts can use their role-specific Study tools.' }, 403);
    }
    const raw = await request.text();
    if (raw.length > 64000) return mobileJson({ error: 'Request too large' }, 413);
    let input: unknown;
    try { input = JSON.parse(raw); } catch { return mobileJson({ error: 'Invalid JSON' }, 400); }
    if (!input || typeof input !== 'object') return mobileJson({ error: 'Invalid request' }, 400);
    const payload = input as {message?: unknown; history?: unknown};
    if (typeof payload.message !== 'string' || !payload.message.trim() || payload.message.length > 4000 ||
        !Array.isArray(payload.history) || payload.history.length > 12 ||
        !payload.history.every((x: unknown) => x && typeof x === 'object' &&
          ['user','assistant'].includes(String((x as {role?: unknown}).role)) &&
          typeof (x as {content?: unknown}).content === 'string' && String((x as {content?: unknown}).content).length <= 12000)) {
      return mobileJson({ error: 'Invalid conversation' }, 400);
    }
    // No caller-selected provider, plan, identity, or metering source.
    const sanitized = new NextRequest(request.url, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ message: payload.message, history: payload.history, source: 'ai_tutor' }),
    });
    const response = await inMobileContext(ctx, () => studyChat(sanitized));
    const headers = new Headers(response.headers);
    headers.set('Cache-Control', 'private, no-store');
    return new Response(response.body, { status: response.status, headers });
  } catch {
    return mobileJson({ error: 'AI Tutor unavailable' }, 503);
  }
}
