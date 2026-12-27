const vm=require('node:vm'), fs=require('node:fs'), assert=require('node:assert/strict');
let click,tick,now=0;
const frames=[];
const node=text=>({innerText:text, isConnected:true, closest:()=>null,contains:()=>false,getClientRects:()=>[1]});
const status=node('Accepted'), nodes=[status];
const env=vm.createContext({
  petAutoOptions:{platform:'Accoding'},crypto:require('node:crypto'),
  document:{querySelectorAll:()=>nodes,addEventListener:(_,fn)=>click=fn,removeEventListener:()=>click=null},
  chrome:{runtime:{onMessage:{addListener(){},removeListener(){}},sendMessage:async m=>{if(m.data)frames.push(m.data);return true;}}},
  setInterval:fn=>tick=fn,clearInterval:()=>tick=null,Date:{now:()=>now}
});
for(const file of ['judge.js','auto.js'])vm.runInContext(fs.readFileSync(__dirname+'/extension/'+file,'utf8'),env);
const submit=(isTrusted=true)=>click({isTrusted,target:{closest:()=>({innerText:'提交代码'})}});
const step=(text,ms=900)=>{status.innerText=text;now+=ms;tick();};
submit(false);assert.equal(frames.length,0);
submit();step('Accepted');step('Accepted');
assert.equal(frames.at(-1).status,'WATCHING');
step('Pending');step('Judging 1/2');step('Accepted');step('Accepted');
assert.equal(frames.at(-1).status,'ACCEPTED');
assert.equal(tick,null);
const first=frames.at(-1).id;
submit();step('Judging');step('Wrong Answer');step('Wrong Answer');
assert.equal(frames.at(-1).status,'REJECTED');
assert.notEqual(first,frames.at(-1).id);
submit();nodes.push(node('Running'));step('Compiling');
assert.equal(frames.at(-1).status,'LOST');
nodes.pop();submit();step("Accepted",31000);assert.equal(frames.at(-1).status,"LOST");submit();step('Running');status.isConnected=false;step('Accepted');
assert.equal(frames.at(-1).status,'LOST');
// 模拟宿主暂时不在线。只有收到肯定答复后才能删除对应的任务。
(async()=>{
  await new Promise(setImmediate);
  const retries=new Map(), finished=[], sent=[];
  let failures=2;
  env.setTimeout=(fn,ms)=>{retries.set(ms,fn);return ms;};
  env.clearTimeout=ms=>retries.delete(ms);
  env.chrome.runtime.sendMessage=async m=>{
    if(m.action==='ojFinished') finished.push(m.id);
    if(m.data?.status==='ACCEPTED') {
      sent.push(m.data.id);
      if(failures--===2) throw Error('通信中断');
      return failures<0;
    }
    return true;
  };
  const complete=async()=>{
    status.isConnected=true;status.innerText='';
    submit();step('Judging');step('Accepted');step('Accepted');
    await new Promise(setImmediate);
  };
  const retry=async ms=>{
    const run=retries.get(ms);
    assert.ok(run);retries.delete(ms);await run();
  };
  await complete();
  assert.equal(finished.length,0);
  await retry(500);
  assert.equal(finished.length,0);
  submit();
  await retry(1000);
  assert.deepEqual(sent,[sent[0],sent[0],sent[0]]);
  assert.deepEqual(finished,[sent[0]]);
  assert.ok(tick,'旧任务的确认不得停止新任务');
  failures=10;
  await complete();
  const offline=sent.at(-1);
  for(const ms of [500,1000,2000]) await retry(ms);
  assert.equal(sent.filter(id=>id===offline).length,4);
  assert.ok(!finished.includes(offline));
  assert.equal(retries.size,0);
  await complete();
  assert.equal(retries.size,1);
  env.stopPetAuto();
  assert.equal(retries.size,0);
  assert.equal(click,null);
  console.log('automatic judge and bounded delivery checks passed');
})().catch(e=>{console.error(e);process.exitCode=1});
