// @vitest-environment node
import {describe,it,expect,vi} from 'vitest';
vi.mock('server-only',()=>({}));
vi.mock('@supabase/supabase-js',()=>({
  createClient:(_url:string,_key:string,opt:{global:{headers:{Authorization:string}}})=>({
    auth:{getUser:async(token?:string)=>{
      await Promise.resolve();
      if(!token||token==='expired'||opt.global.headers.Authorization!=='Bearer '+token){
        return {data:{user:null},error:new Error('Session rejected')};
      }
      return {data:{user:{id:token}},error:null};
    }}
  })
}));
import {authenticateMobile, currentMobileClient,inMobileContext,mobileJson} from './mobile-context';

const authenticate=(v:string)=>authenticateMobile(new Request('https://study.invalid/api/mobile/wallet',{headers:{Authorization:v}}));
describe('Mobile sessions',()=>{
  it('rejects missing credentials and invalid sessions',async()=>{
    for(const h of ['','Basic token','Bearer a b','Bearer expired','Bearer '+ 'a'.repeat(16385)]){
      expect(await authenticate(h)).toBeNull();
    }
    expect(currentMobileClient()).toBeUndefined();
  });
  it('isolates parallel requests and restores the browser path',async()=>{
    const result=await Promise.all(['user1','user2','user3'].map(async id=>{
      const ctx=await authenticate('Bearer '+id);
      if(!ctx)throw new Error('Test session was not accepted');
      return inMobileContext(ctx,async()=>{
        await new Promise(resolve=>setTimeout(resolve,id==='user2'?1:10));
        const client=currentMobileClient();
        expect(client).toBe(ctx.client);
        return (await client!.auth.getUser()).data.user?.id;
      });
    }));
    expect(result).toEqual(['user1','user2','user3']);
    expect(currentMobileClient()).toBeUndefined();
  });
  it('clears scope on failure and forbids caching',async()=>{
    const ctx=await authenticate('Bearer abc');
    expect(()=>inMobileContext(ctx!,()=>{throw new Error('abort');})).toThrow('abort');
    expect(currentMobileClient()).toBeUndefined();
    expect(mobileJson({error:'no'},401).headers.get('Cache-Control')).toContain('no-store');
  });
});
