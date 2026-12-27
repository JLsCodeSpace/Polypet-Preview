// 从界面可见的列与标签建立匿名样本，运行实际内容脚本和 worker。
const fs=require('node:fs'), vm=require('node:vm'), assert=require('node:assert/strict');
const run=(env,file)=>vm.runInContext(fs.readFileSync(__dirname+'/extension/'+file+'.js','utf8'),env);
let time=Date.parse('2026-12-19T00:00:00+08:00');
const frames=[], storage={token:'test'};
const noop=()=>{};
const common={crypto:require('node:crypto'),URL,Date:class extends Date{static now(){return time;}}};
const area={get:async()=>storage,set:async data=>Object.assign(storage,JSON.parse(JSON.stringify(data)))};
const worker=vm.createContext({...common,send:async(_,data)=>frames.push(data),
  chrome:{runtime:{onMessage:{addListener:noop}},storage:{local:area,session:area}}});
run(worker,'site-worker');
function page(host,path,doc,tab=1) {
  const location=new URL('https://'+host+path);
  let tick,click;
  const sender={tab:{id:tab,openerTabId:1},frameId:0,url:location.href};
  const ctx=vm.createContext({...common,location,document:{...doc,addEventListener:(_,fn)=>click=fn},
    setInterval:fn=>tick=fn,chrome:{runtime:{onMessage:{addListener:noop},
      sendMessage:async m=>structuredClone(await worker.siteEvent(m,sender))}}});
  for(const file of ['judge','sites','site-watch']) run(ctx,file);
  return {click:label=>click({isTrusted:true,target:{closest:()=>({innerText:label})}}),
    async poll(n=4){await new Promise(setImmediate);while(n--){time+=1200;await tick();}}};
}
const acc='accoding.buaa.edu.cn',luo='www.luogu.com.cn';
const cell=(id,user,verdict,age='刚刚')=>({textContent:String(id),closest:()=>({
  cells:[{innerText:age}],querySelector:s=>s.includes('user')?{pathname:'/user/'+user+'/index'}:{innerText:verdict}
})});
(async()=>{
  const accDoc={querySelector:()=>({pathname:'/user/8/index'}),querySelectorAll:()=>[]};
  const submit=page(acc,'/problem/1/index',accDoc);
  submit.click('提交代码');await submit.poll(0);assert.equal(frames.length,0);
  submit.click('确认提交');await submit.poll(0);
  assert.equal(frames.at(-1).status,'WATCHING');
  let rows=[cell(100,9,'Accepted'),cell(99,8,'Compile Error','6 天 14 小时前')];
  const list=page(acc,'/problem/1/submission',{querySelectorAll:()=>rows},2);
  await list.poll();assert.equal(frames.length,1);
  rows.push(cell(101,8,'Judging'));await list.poll();
  assert.equal(frames.at(-1).text,'Judging');
  rows=[cell(101,8,'Accepted','10 秒前')];await list.poll();
  assert.equal(frames.at(-1).status,'ACCEPTED');
  const count=frames.length;
  await list.poll();assert.equal(frames.length,count);
  const form=page(luo,'/problem/B4324#submit',{querySelectorAll:()=>[{textContent:'个人中心',pathname:'/user/8'}]});
  form.click('提交答案');await form.poll(0);assert.equal(frames.length,count);
  form.click('提交评测');await form.poll(0);
  const detail=user=>({querySelector:()=>({querySelector:()=>({pathname:'/problem/B4324'}),
    querySelectorAll:s=>s.startsWith('a')?[{pathname:'/user/'+user,innerText:'demo'}]:Object.entries({'评测状态':'Unaccepted','评测分数':'60','提交时间':'2026-12-19 00:00:20'}).map(([innerText,v])=>({innerText,closest:()=>false,nextElementSibling:{innerText:v}})),
    innerText:'评测状态\nUnaccepted\n评测分数\n60\n提交时间\n2026-12-19 00:00:20\n测试点信息\nAccepted'})});
  await page(luo,'/record/123',detail(9),3).poll();
  assert.equal(frames.at(-1).status,'WATCHING');
  await page(luo,'/record/124',detail(8),4).poll();
  assert.equal(frames.at(-1).status,'REJECTED');
  assert.ok(frames.at(-1).text.includes('60'));
  const api=vm.createContext({});
  run(api,'judge');run(api,'sites');
  const t={problem:'1',user:'8',start:time,floor:120};
  const r={problem:'1',user:'8',id:'121',time:'刚刚'};
  for(const changes of [{user:'9'},{problem:'2'},{id:'120'},{time:'3 天前'}])
    assert.equal(api.petSites.match(t,[{...r,...changes}],time),null);
  assert.equal(api.petSites.match(t,[r,{...r,id:'122'}],time),null);
  assert.equal(api.petSites.match({...t,record:'121'},[r],time+1800000).id,'121');
  assert.equal(api.petSites.verdict('Unshown','洛谷'),null);
  assert.equal(api.petSites.verdict('Unaccepted','洛谷').status,'REJECTED');
  assert.equal(api.petSites.verdict('Accepted','洛谷').status,'ACCEPTED');
  submit.click('确认提交');await submit.poll(0);
  time+=2000;submit.click('确认提交');await submit.poll(0);
  assert.equal(frames.at(-2).status,'STOPPED');
  rows=[cell(130,8,'Compile Error')];await list.poll(6);
  assert.equal(frames.at(-1).status,'REJECTED');
  // 提交页没有序号。首屏只显示两秒前的通过记录，新一行稍后才出现。
  const stamp=ms=>new Date(ms+8*3600000).toISOString().slice(0,19).replace('T',' ');
  submit.click('确认提交');await submit.poll(0);
  const start=time,firstId=frames.at(-1).id;
  rows=[cell(140,8,'Accepted',stamp(start-2000))];
  const fresh=page(acc,'/problem/1/submission',{querySelectorAll:()=>rows},5);
  await fresh.poll(5);
  assert.equal(frames.at(-1).status,'WATCHING');
  rows.unshift(cell(141,8,'Wrong Answer',stamp(start+1000)));
  await fresh.poll(5);
  assert.deepEqual(frames.filter(f=>f.id===firstId).map(f=>f.status),['WATCHING','REJECTED']);

  // 首屏只有「刚刚」时，不能认领已经结束的旧记录。
  submit.click('确认提交');await submit.poll(0);
  rows=[cell(150,8,'Accepted')];
  const vague=page(acc,'/problem/1/submission',{querySelectorAll:()=>rows},6);
  await vague.poll(6);
  assert.equal(frames.at(-1).status,'WATCHING');
  rows.unshift(cell(151,8,'Judging'));
  await vague.poll(4);
  assert.equal(frames.at(-1).text,'Judging');
  const boundId=frames.at(-1).id;
  // 第二次提交迟迟不出现时，第一条绑定记录仍可独立结束。
  submit.click('确认提交');await submit.poll(0);
  const pendingId=frames.at(-1).id;
  rows=[cell(151,8,'Accepted')];
  await vague.poll(6);
  assert.equal(frames.filter(f=>f.id===boundId).at(-1).status,'ACCEPTED');
  assert.equal(frames.filter(f=>f.id===pendingId).at(-1).status,'WATCHING');
  rows.unshift(cell(152,8,'Wrong Answer'));
  await vague.poll(4);
  assert.equal(frames.filter(f=>f.id===pendingId).at(-1).status,'REJECTED');
  const scripts=new Map();
  const injected=[];
  worker.chrome.scripting={
    getRegisteredContentScripts:async({ids})=>ids.map(id=>scripts.get(id)).filter(Boolean),
    registerContentScripts:async entries=>entries.forEach(e=>scripts.set(e.id,e)),
    unregisterContentScripts:async({ids})=>ids.forEach(id=>scripts.delete(id)),
    executeScript:async d=>injected.push(d.target.tabId)
  };
  worker.chrome.permissions={contains:async()=>true,remove:async()=>true};
  worker.chrome.tabs={query:async()=>[{id:10},{id:11,incognito:true}],sendMessage:async()=>true};
  worker.disableAuto=async()=>{};
  area.remove=async key=>delete storage[key];
  assert.equal(await worker.siteToggle('example.org',true),false);
  await worker.siteToggle(acc,true);
  await worker.siteToggle(acc,true);
  assert.equal(scripts.size,1);
  assert.equal(scripts.get('pet-accoding').persistAcrossSessions,true);
  assert.ok(!injected.includes(11));
  await worker.siteToggle(acc,false);
  assert.equal(scripts.size,0);
  assert.equal(storage['site:'+acc],undefined);
  console.log('site transitions OK',frames.map(f=>f.status));
})().catch(e=>{console.error(e);process.exitCode=1});
