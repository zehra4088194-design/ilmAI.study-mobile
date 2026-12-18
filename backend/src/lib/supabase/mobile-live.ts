import 'server-only';
import { randomUUID } from 'node:crypto';
import { z } from 'zod';
import { currentMobileClient, mobileJson } from './mobile-context';
import { createServiceClient } from './service';
import { getLiveSessionForViewer } from '@/lib/live-classes/access';
import { isLiveClassConfigured, getLiveClassRoomServiceClient } from '@/lib/live-classes/livekit';
import { createNotificationsIfEnabled } from '@/lib/notifications/preferences';

const input = z.discriminatedUnion('action', [
  z.object({ action: z.literal('start'), classId: z.string().uuid(), title: z.string().trim().min(1).max(120) }).strict(),
  z.object({ action: z.literal('end'), sessionId: z.string().uuid() }).strict(),
]);

export async function manageLiveClass(req: Request) {
  const client = currentMobileClient();
  if (!client) return mobileJson({ error: 'Sign in first.' }, 401);
  const { data: { user } } = await client.auth.getUser();
  if (!user || user.is_anonymous) return mobileJson({ error: 'Sign in first.' }, 401);
  const parsed = input.safeParse(await req.json().catch(() => null));
  if (!parsed.success) return mobileJson({ error: 'Check the session details.' }, 400);
  const body = parsed.data;
  const denied = () => mobileJson({ error: 'Only the teacher of this class can manage the session.' }, 403);
  const db = client as any;
  if (body.action === 'end') {
    const ctx = await getLiveSessionForViewer(client, body.sessionId, user.id);
    if (ctx?.role !== 'teacher') return denied();
    if (ctx.session.status !== 'live') return mobileJson({ ended: true });
    const { data, error } = await db.from('class_live_sessions')
      .update({ status: 'ended', ended_at: new Date().toISOString() })
      .eq('id', body.sessionId).eq('status', 'live').select('id').single();
    if (error || !data) return mobileJson({ error: 'Refresh this class and try again.' }, 409);
    try {
      await getLiveClassRoomServiceClient().deleteRoom(ctx.session.livekit_room_name);
    } catch {
      return mobileJson({ ended: true, warning: 'Session closed. Media server disconnection could not be confirmed.' });
    }
    return mobileJson({ ended: true });
  }
  const { data: klass } = await db.from('teacher_classes').select('id,name')
    .eq('id', body.classId).eq('teacher_id', user.id).maybeSingle();
  if (!klass) return denied();
  if (!isLiveClassConfigured()) return mobileJson({ error: 'Live video is not configured on Study yet.' }, 503);
  const active = await db.from('class_live_sessions').select('id').eq('class_id', body.classId)
    .eq('status', 'live').order('started_at', { ascending: false }).limit(1);
  if (active.error) return mobileJson({ error: 'Could not check existing sessions.' }, 503);
  if (active.data?.[0]) return mobileJson({ id: active.data[0].id, existing: true });
  const { data: session, error } = await db.from('class_live_sessions').insert({
    class_id: body.classId, title: body.title, livekit_room_name: 'class-' + randomUUID(),
    created_by: user.id, status: 'live',
  }).select('id').single();
  if (error || !session) return mobileJson({ error: 'Could not start the class.' }, 409);
  // An unavailable push service must never cause the teacher to create another session.
  try {
    const { data: students, error: rosterError } = await db.from('class_enrollments').select('student_id').eq('class_id', body.classId);
    if (rosterError) throw rosterError;
    if (students?.length) {
      const result = await createNotificationsIfEnabled(createServiceClient(), 'studyReminders',
        students.map((row: { student_id: string }) => ({
          user_id: row.student_id, type: 'SYSTEM', title: klass.name + ' is live now',
          message: body.title, link: '/live-class/' + session.id,
        })));
      if (result?.error) throw result.error;
    }
  } catch {
    return mobileJson({ id: session.id, warning: 'Class started. Delivery of notifications could not be confirmed.' });
  }
  return mobileJson({ id: session.id });
}
