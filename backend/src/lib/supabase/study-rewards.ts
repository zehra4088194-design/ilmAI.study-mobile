import {verify} from 'node:crypto';
import {z} from 'zod';

type VerificationKey={keyId:number;base64:string};
let cache:{until:number;keys:VerificationKey[]}|undefined;
export async function verificationKeys(){
  if(cache&&cache.until>Date.now())return cache.keys;
  const response=await fetch('https://www.gstatic.com/admob/reward/verifier-keys.json',{
    redirect:'error',signal:AbortSignal.timeout(4000),cache:'no-store',
  });
  if(!response.ok)throw Error('Keys unavailable');
  const {keys}=z.object({keys:z.array(z.object({keyId:z.number().int(),base64:z.string().min(16)})).min(1)}).parse(await response.json());
  cache={until:Date.now()+3600000,keys};
  return keys;
}
export function verifiedReceipt(query:string,keys:VerificationKey[],expectedUnit:string,now=Date.now()){
  if(query.length>8192||!expectedUnit)return null;
  const parts=/^(.+)&signature=([A-Za-z0-9_-]+={0,2})&key_id=(\d+)$/.exec(query);
  if(!parts)return null;
  const [,message,sig,keyId]=parts;
  const key=keys.find(k=>String(k.keyId)===keyId);
  if(!key||!verify('sha256',Buffer.from(message,'utf8'),{
    key:Buffer.from(key.base64,'base64'),format:'der',type:'spki'
  },Buffer.from(sig,'base64url')))return null;
  const params=new URLSearchParams(message);
  const names=[...params.keys()];
  if(names.length!==new Set(names).size||params.has('signature')||params.has('key_id'))return null;
  const uid=params.get('user_id'),id=params.get('transaction_id'),time=Number(params.get('timestamp'));
  if(!z.string().uuid().safeParse(uid).success||!id||id.length>256||!Number.isSafeInteger(time)||
    time>now+60000||time<now-15*60000||params.get('custom_data')!=='study-paper'||
    params.get('ad_unit')!==expectedUnit||!(Number(params.get('reward_amount'))>0))return null;
  return {user_id:uid!,transaction_id:id};
}
