// @vitest-environment node
import { beforeEach, describe, expect, it, vi } from 'vitest';
const state = vi.hoisted(() => ({
  client: vi.fn(), viewer: vi.fn(), deleteRoom: vi.fn(), configured: vi.fn(), from: vi.fn(),
}));
vi.mock('server-only', () => ({}));
vi.mock('./mobile-context', () => ({ currentMobileClient: state.client, mobileJson: (body: unknown, status = 200) => Response.json(body, {status}) }));
vi.mock('./service', () => ({createServiceClient: vi.fn()}));
vi.mock('@/lib/notifications/preferences', () => ({createNotificationsIfEnabled: vi.fn()}));
vi.mock('@/lib/live-classes/access', () => ({getLiveSessionForViewer: state.viewer}));
vi.mock('@/lib/live-classes/livekit', () => ({isLiveClassConfigured: state.configured, getLiveClassRoomServiceClient: () => ({deleteRoom: state.deleteRoom})}));
import {manageLiveClass} from './mobile-live';
const id='10000000-1111-4111-8111-111111111111';
const call=(body:object)=>manageLiveClass(new Request('https://example.invalid/', {method:'POST',body:JSON.stringify(body)}));
describe('Mobile class management',()=>{
  beforeEach(()=>{
    vi.clearAllMocks();
    state.client.mockReturnValue({auth:{getUser:async()=>({data:{user:{id}}})},from:state.from});
  });
  it('requires a mobile session',async()=>{
    state.client.mockReturnValueOnce(undefined);
    expect((await call({})).status).toBe(401);
  });
  it('rejects caller-selected room names and identities',async()=>{
    expect((await call({action:'start',classId:id,title:'Physics',teacherId:id})).status).toBe(400);
    expect((await call({action:'end',sessionId:id,room:'other'})).status).toBe(400);
    expect(state.from).not.toHaveBeenCalled();
  });
  it('does not let a student close a room',async()=>{
    state.viewer.mockResolvedValueOnce({role:'student'});
    expect((await call({action:'end',sessionId:id})).status).toBe(403);
    expect(state.deleteRoom).not.toHaveBeenCalled();
    expect(state.from).not.toHaveBeenCalled();
  });
  it('uses the server room name only after a successful session update',async()=>{
    state.viewer.mockResolvedValueOnce({role:'teacher',session:{status:'live',livekit_room_name:'actual'}});
    const builder={update:vi.fn().mockReturnThis(),eq:vi.fn().mockReturnThis(),select:vi.fn().mockReturnThis(),single:async()=>({data:{id}})};
    state.from.mockReturnValueOnce(builder);
    expect((await call({action:'end',sessionId:id})).status).toBe(200);
    expect(state.deleteRoom).toHaveBeenCalledWith('actual');
  });
});
