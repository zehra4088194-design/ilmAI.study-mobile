import 'server-only';
import { AsyncLocalStorage } from 'node:async_hooks';
import { createClient as createSupabaseClient, type SupabaseClient, type User } from '@supabase/supabase-js';
import type { Database } from './database.types';

type MobileContext = { client: SupabaseClient<Database>; user: User };
const scope = new AsyncLocalStorage<MobileContext>();
export const currentMobileClient = () => scope.getStore()?.client;

// Only an explicit native API route may enter this scope. No browser auth is changed.
export async function authenticateMobile(request: Request): Promise<MobileContext | null> {
  const match = /^Bearer ([A-Za-z0-9_.-]+)$/.exec(request.headers.get('authorization') || '');
  if (!match || match[1].length > 16384) return null;
  const token = match[1];
  const client = createSupabaseClient<Database>(
    process.env.NEXT_PUBLIC_SUPABASE_URL!,
    process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,
    {
      global: { headers: { Authorization: `Bearer ${token}` } },
      auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
    }
  );
  const originalGetUser = client.auth.getUser.bind(client.auth);
  const { data: { user }, error } = await originalGetUser(token);
  if (error || !user) return null;
  // Existing AI handlers call auth.getUser() with no argument. This client has no cookie
  // session, so bind the verified request JWT explicitly rather than trusting local claims.
  client.auth.getUser = () => originalGetUser(token);
  return { client, user };
}

export function inMobileContext<T>(ctx: MobileContext, run: () => T): T {
  return scope.run(ctx, run);
}

export function mobileJson(data: unknown, status = 200) {
  return Response.json(data, { status, headers: { 'Cache-Control': 'private, no-store' } });
}
