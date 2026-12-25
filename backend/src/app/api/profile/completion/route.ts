import { NextRequest, NextResponse } from 'next/server';
import { createClient } from '@/lib/supabase/server';
import { completionView, getStudentCompletionState, saveMissingStudentProfile } from '@/lib/supabase/student-profile-completion';

export async function GET() {
  const supabase = await createClient();
  const { data: { user } } = await supabase.auth.getUser();
  if (!user) return NextResponse.json({ error: 'Login required' }, { status: 401 });
  return NextResponse.json(completionView(await getStudentCompletionState(supabase, user.id)), { headers: { 'Cache-Control': 'private, no-store' } });
}

export async function POST(req: NextRequest) {
  const supabase = await createClient();
  const { data: { user } } = await supabase.auth.getUser();
  if (!user) return NextResponse.json({ error: 'Login required' }, { status: 401 });
  const input: unknown = await req.json().catch(() => null);
  const result = await saveMissingStudentProfile(supabase, user.id, input);
  return NextResponse.json(result, { status: result.success ? 200 : result.status, headers: { 'Cache-Control': 'private, no-store' } });
}
