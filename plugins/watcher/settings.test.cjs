// 模拟浏览器休眠后重新获取桌宠策略，验证暂停不撤权。
const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const flags={downloads:true,judge:true,accoding:true,luogu:true,xiji:true};
const hosts=['accoding.buaa.edu.cn','www.luogu.com.cn'];
const grants=new Set(),scripts=new Set(),alarms=new Set();
let resumed=0, stopped=0, online=true, tick;
const data={token:'example'};
const local={get:async()=>data,set:async v=>Object.assign(data,v),remove:async k=>delete data[k]};
const ctx=vm.createContext({navigator:{userAgent:'Edg/120'},AbortSignal,
  fetch:async (_,opts)=>{
    assert.equal(opts.headers.Authorization,'Bearer example');
    assert.equal(opts.headers['X-Pet-Browser'],'Edge');
    return {ok:online,json:async()=>({...flags})};
  },
  chrome:{runtime:{onMessage:{addListener(){}}},storage:{local,session:local},
    alarms:{get:async k=>alarms.has(k),create:async k=>alarms.add(k),onAlarm:{addListener:f=>tick=f}},
    permissions:{contains:async({origins})=>grants.has(new URL(origins[0]).host),
      remove:async()=>assert.fail('暂停不应触发撤权')},
    scripting:{getRegisteredContentScripts:async({ids})=>ids.filter(id=>scripts.has(id)),
      registerContentScripts:async list=>list.forEach(s=>scripts.add(s.id)),
      unregisterContentScripts:async({ids})=>ids.forEach(id=>scripts.delete(id))},
    tabs:{query:async()=>[]}},
  enqueue:job=>job(),stopTracking:async()=>stopped++,resume:async()=>resumed++});
for (const f of ['site-worker','settings']) vm.runInContext(fs.readFileSync(__dirname+'/extension/'+f+'.js','utf8'),ctx);
(async()=>{
  await ctx.refreshSettings();
  assert.equal(scripts.size,0);
  assert.ok(alarms.has('pet-settings'));
  hosts.forEach(h=>grants.add(h));
  await ctx.refreshSettings();
  assert.equal(scripts.size,2);
  flags.accoding=flags.downloads=false;
  await ctx.refreshSettings();
  assert.deepEqual([...scripts],['pet-www']);
  assert.equal(stopped,1);
  flags.accoding=flags.downloads=true;
  await ctx.refreshSettings();
  assert.equal(resumed,1);
  assert.equal(scripts.size,2);
  online=false;
  await assert.rejects(ctx.refreshSettings);
  assert.equal(scripts.size,2);
  console.log('authorization, pause, resume and offline checks passed');
})().catch(e=>{console.error(e);process.exitCode=1});
