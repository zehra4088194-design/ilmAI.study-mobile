import {describe,it,expect} from 'vitest';
import {generateKeyPairSync,sign} from 'node:crypto';
import {verifiedReceipt} from './study-rewards';
const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const keys=[{keyId:42,base64:pair.publicKey.export({type:'spki',format:'der'}).toString('base64')}];
const now=1800000000000;
const uid='00000000-0000-4000-8000-000000000001';
const body='ad_unit=123&custom_data=study-paper&reward_amount=1&timestamp='+now+'&transaction_id=one&user_id='+uid;
function signed(msg:string){
 return msg+'&signature='+sign('sha256',Buffer.from(msg),pair.privateKey).toString('base64url')+'&key_id=42';
}
describe('Study rewarded paper callback',()=>{
 it('accepts a signed receipt for the configured placement',()=>{
  expect(verifiedReceipt(signed(body),keys,'123',now)).toEqual({user_id:uid,transaction_id:'one'});
 });
 it('rejects mismatched placement, signatures, order and age',()=>{
  const q=signed(body);
  for(const input of [body,q.replace('one','two'),q+'&extra=1',q.replace('key_id=42','key_id=99'),signed(body+'&user_id='+uid),signed(body.replace('study-paper','other'))])
   expect(verifiedReceipt(input,keys,'123',now)).toBeNull();
  expect(verifiedReceipt(q,keys,'456',now)).toBeNull();
  expect(verifiedReceipt(q,keys,'123',now+1000000)).toBeNull();
 });
});
