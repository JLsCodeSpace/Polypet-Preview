// 站点开关通过可选主机权限和持久化脚本注册实现。会话只保留在浏览器内存中。
const siteHosts={'accoding.buaa.edu.cn':'Accoding','www.luogu.com.cn':'洛谷'};
const siteFiles=['judge.js','sites.js','site-watch.js'];
const registration=host=>'pet-'+host.split('.')[0];
async function siteToggle(host,on,revoke=true) {
  if(!Object.hasOwn(siteHosts,host)) return false;
  const id=registration(host), pattern='https://'+host+'/*';
  const existing=await chrome.scripting.getRegisteredContentScripts({ids:[id]});
  if(on && !(await chrome.permissions.contains({origins:[pattern]}))) return false;
  if(on && !existing.length) await chrome.scripting.registerContentScripts([
    {id,matches:[pattern],js:siteFiles,runAt:'document_idle',persistAcrossSessions:true}
  ]);
  if(!on && existing.length) await chrome.scripting.unregisterContentScripts({ids:[id]});
  for(const tab of await chrome.tabs.query({url:pattern})) {
    if(tab.incognito) continue;
    try {
      if(on) {
        await disableAuto(tab.id);
        await chrome.scripting.executeScript({target:{tabId:tab.id},files:siteFiles});
      } else await chrome.tabs.sendMessage(tab.id,{siteStop:true});
    } catch {} // 标签可能已关闭，下次导航按注册状态加载。
  }
  if(!on) {
    const key='site:'+host;
    const {token}=await chrome.storage.local.get('token');
    const pending=(await chrome.storage.session.get(key))[key] || [];
    await chrome.storage.session.remove(key);
    if(token) await Promise.all(pending.filter(t=>!t.done).map(t=>
      publish(token,t,'STOPPED','已关闭本站监测').catch(()=>{})));
    if(revoke) await chrome.permissions.remove({origins:[pattern]});
  }
  return true;
}
async function publish(token,task,status,text,sender) {
  await send(token,{id:task.id,name:task.name,text,status},true,sender);
}
async function siteEvent(msg,sender) {
  const {token}=await chrome.storage.local.get('token');
  if(!sender.tab) {
    if(msg.action==='siteToggle' && (!msg.on || token)) return siteToggle(msg.host,msg.on);
    return false;
  }
  if(!token || sender.tab.incognito || sender.frameId!==0) return false;
  const url=new URL(sender.url),host=url.hostname,site=siteHosts[host];
  if(!site || url.protocol!=='https:') return false;
  const config=(await chrome.storage.local.get('policy')).policy;
  if(config && !(site==='洛谷'?config.luogu:config.accoding)) return false;
  const key='site:'+host, now=Date.now();
  const tasks=((await chrome.storage.session.get(key))[key] || []).filter(t=>now-t.start<3600000);
  const save=()=>chrome.storage.session.set({[key]:tasks});
  if(msg.action==='siteStart') {
    if(!/^[A-Za-z0-9_-]{1,32}$/.test(msg.problem) || url.pathname.split('/')[2]!==msg.problem) return false;
    const task={start:Math.min(now,msg.clickedAt || now),id:'oj-'+crypto.randomUUID(),problem:msg.problem,tab:sender.tab.id,
      name:site+' · '+msg.problem,user:msg.user,floor:msg.floor || 0};
    if(!task.user) {
      await publish(token,task,'LOST','未识别当前账号，请手动点选');
      return false;
    }
    // 同一题再次提交时，已绑定的旧记录仍按序号跟踪，未绑定的旧任务停止。
    for (const old of tasks.filter(t=>!t.done && !t.record && t.problem===task.problem && t.user===task.user)) {
      old.done=true;
      await publish(token,old,'STOPPED','新提交替代了未定位的记录').catch(()=>{});
    }
    tasks.unshift(task);
    tasks.splice(20);
    await save();
    await publish(token,task,'WATCHING','已点击提交，等待评测页');
    return true;
  }
  if(msg.action==='siteGet') {
    const eligible=tasks.filter(t=>!t.done && (!msg.problem || t.problem===msg.problem)
      && (!t.record || !msg.record || t.record===msg.record));
    // 一张榜单可同时显示多次提交。已绑定的记录继续检查，不等待新提交匹配。
    if(site==='Accoding') {
      if(!msg.problem) return [];
      const assigned=tasks.filter(t=>t.record).map(t=>t.record);
      return eligible.map(t=>t.record?t:{...t,assigned});
    }
    if(!msg.problem && msg.record && eligible.length>1) {
      const matching=eligible.filter(t=>t.problem===msg.detailProblem);
      if(matching.length===1) return matching[0];
    }
    const exact=eligible.find(t=>msg.record && t.record===msg.record);
    if(exact) return exact;
    const linked=eligible.filter(t=>[sender.tab.id,sender.tab.openerTabId].includes(t.tab));
    const candidates=linked.length?linked:eligible;
    if(candidates.length!==1) return null;
    return candidates[0];
  }
  const task=tasks.find(t=>t.id===msg.id && !t.done);
  if(msg.action==='siteHint' && task && !task.record) {
    await publish(token,task,'WATCHING','未匹配到记录，可手动点选总状态');
    return true;
  }
  if(!task || !/^\d+$/.test(msg.record) || task.record && task.record!==msg.record ||
      tasks.some(t=>t!==task && t.record===msg.record)) return false;
  if(msg.action!=='siteResult') return false;
  await publish(token,task,msg.status,msg.text,sender);
  task.record=msg.record;
  task.text=msg.text;
  task.done=msg.status!=='WATCHING';
  await save();
  return true;
}
chrome.runtime.onMessage.addListener((msg,sender,reply)=>{
  if(!msg.action?.startsWith('site')) return false;
  enqueue(async()=>{try {reply(await siteEvent(msg,sender));} catch {reply(false);}});
  return true;
});
