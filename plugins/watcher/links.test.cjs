const vm=require('node:vm'),fs=require('node:fs'),assert=require('node:assert/strict');
const events=[], area={watchSources:[{key:'dl-7',download:7},{key:'web-a',tab:32,documentId:'D',path:'/record/55'}]};
const tab={windowId:4,incognito:false}, item={state:'complete',exists:true};
let path='/record/55';
let token='test';
const env=vm.createContext({AbortController,AbortSignal,setTimeout,clearTimeout,
  chrome:{storage:{session:{get:async()=>area},local:{get:async()=>({token})}},
  downloads:{search:async()=>[item],show:async id=>events.push(id)},
  tabs:{get:async()=>tab,update:async id=>events.push(id)},
  windows:{update:async id=>events.push(id)},
  scripting:{executeScript:async opts=>[{documentId:opts.target.documentIds[0],result:path}]}}});
vm.runInContext(fs.readFileSync(__dirname+'/extension/links.js','utf8'),env);
(async()=>{
  assert.equal(await env.locate('dl-7'),true);
  item.exists=false;
  assert.equal(await env.locate('dl-7'),false);
  assert.equal(await env.locate('web-a'),true);
  path='/record/80';
  assert.equal(await env.locate('web-a'),false);
  tab.incognito=true;
  assert.equal(await env.locate('web-a'),false);
  assert.equal(await env.locate('web-unknown'),false);
  assert.deepEqual(events,[7,32,4]);
  item.exists=true;
  area.watchClient='b'.repeat(32);
  let count=0;
  const ack=[];
  env.fetch=async (url,opts)=>{
    if(url.endsWith('/ack')) {ack.push(opts.headers['X-Pet-Found']);return {};}
    count++;
    if (count===2) return {status:403};
    return {status:200,text:async()=> 'a'.repeat(36)+' dl-7'};
  };
  await env.listenForClicks();
  assert.deepEqual(ack,['true']);
  assert.deepEqual(events,[7,32,4,7]);
  env.fetch=async()=>({status:200,text:async()=>{token='changed';return 'a'.repeat(36)+' dl-7'}});
  await env.listenForClicks();
  assert.deepEqual(events,[7,32,4,7]);
  let ready;
  const started=new Promise(resolve=>ready=resolve);
  env.fetch=(_,opts)=>new Promise((resolve,reject)=>{
    opts.signal.addEventListener('abort',()=>reject(Error('cancelled')));
    ready();
  });
  const pending=env.listenForClicks();
  await started;
  env.stopListening();
  await pending;
  console.log('Return to source checks passed');
})().catch(e=>{console.error(e);process.exitCode=1});
