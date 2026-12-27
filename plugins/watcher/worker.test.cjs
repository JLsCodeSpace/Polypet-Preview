// 用 Node 模拟 MV3 事件与存储，运行实际扩展脚本，无需浏览器或联网。
const vm = require('node:vm');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const read = file => fs.readFileSync(__dirname + '/extension/' + file, 'utf8');
const event = () => ({addListener(fn) {this.fire = fn;}});
const storage = () => {
  const data = {};
  return {get: async () => ({...data}), set: async v => Object.assign(data,v), remove: async k => delete data[k]};
};
const item = {id:7, filename:'C:\\private\\测试.zip', url:'https://example.invalid/private',
  bytesReceived:5, totalBytes:10, state:'in_progress'};
const downloads = {onCreated:event(), onChanged:event(), search: async q => q.id ? [{...item,id:q.id}] : []};
const runtime = {onMessage:event(),onStartup:event(),onInstalled:event()};
const frames = [];
let tick;
const env = vm.createContext({
  crypto:{randomUUID:()=> 'b'.repeat(32)},AbortController,
  navigator:{userAgent:"Edg/123"},chrome:{scripting:{getRegisteredContentScripts:async()=>[]},runtime,permissions:{contains:async()=>false}, tabs:{onUpdated:event(), onRemoved:event()}, downloads, storage:{local:storage(),session:storage()},
    alarms:{onAlarm:event(),get:async()=>null,create(){},clear(){}}},
  importScripts:file => vm.runInContext(read(file),env),
  setTimeout:fn => {tick=fn;}, clearTimeout:() => {}, AbortSignal,
  fetch:async (_,opts) => {if(opts.body) frames.push(JSON.parse(opts.body)); return {status:204,ok:true,json:async()=>({downloads:true,accoding:true,luogu:true,xiji:true,judge:true})};}
});
vm.runInContext(read('worker.js'), env);
const call = action => new Promise(resolve => runtime.onMessage.fire({action,token:'a'.repeat(36)}, {}, resolve));
const flush = () => vm.runInContext('queue',env);
(async () => {
  assert.match(await call('pair'), /成功/);
  downloads.onCreated.fire({...item,incognito:true});
  await flush();
  assert.equal(frames.length,0);
  downloads.onCreated.fire(item);
  await flush();
  assert.deepEqual(frames[0],{id:'b'.repeat(32)+'-7',name:'测试.zip',received:5,total:10,state:'ACTIVE'});
  item.bytesReceived=8;
  await tick();
  assert.equal(frames.at(-1).received,8);
  item.paused=true;
  await downloads.onChanged.fire({id:7});
  assert.equal(frames.at(-1).state,'PAUSED');
  item.state='complete';
  await downloads.onChanged.fire({id:7});
  assert.equal(frames.at(-1).state,'COMPLETE');
  item.state="in_progress";
  downloads.onCreated.fire(item);
  downloads.onCreated.fire({...item,id:8});
  await flush();
  assert.deepEqual(frames.slice(-2).map(f=>f.id.slice(33)),["7","8"]);
  await call("off");
  assert.equal((await env.chrome.storage.session.get()).watchSources,undefined);
  assert.equal((await env.chrome.storage.session.get()).watchClient,undefined);
  const count = frames.length;
  downloads.onCreated.fire(item);
  await flush();
  assert.equal(frames.length,count);
  console.log('watcher extension simulation passed');
})();
