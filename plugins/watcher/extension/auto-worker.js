// 只保存当前标签、来源站点和临时任务号。不申请全站读取权限。
const autoKey = id => 'oj-tab-' + id;
async function autoRead(id) {
  const key=autoKey(id);
  return (await chrome.storage.session.get(key))[key];
}
async function disableAuto(id) {
  await chrome.storage.session.remove(autoKey(id));
  try { await chrome.tabs.sendMessage(id,{stop:true}); } catch {}
}
async function injectAuto(id, options) {
  const target={tabId:id};
  await chrome.scripting.executeScript({target,func:opts=>{globalThis.petAutoOptions=opts;},args:[options]});
  await chrome.scripting.executeScript({target,files:['judge.js','auto.js']});
}
chrome.tabs.onRemoved.addListener(id=>chrome.storage.session.remove(autoKey(id)));
chrome.tabs.onUpdated.addListener((id, change, tab)=>{
  if (change.status!=='complete') return;
  enqueue(async()=>{
    const options=await autoRead(id);
    if (!options) return;
    if (!tab.url || new URL(tab.url).origin!==options.origin) return disableAuto(id);
    const [check]=await chrome.scripting.executeScript({target:{tabId:id},func:()=>!!globalThis.stopPetAuto});
    if (!check.result) await injectAuto(id,options);
  });
});
chrome.runtime.onMessage.addListener((msg,sender,reply)=>{
  if (!['ojBegin','ojFinished','ojEnable','ojDisable'].includes(msg.action)) return false;
  enqueue(async()=>{
    try {
      const id=sender.tab?.id ?? msg.tabId;
      if (!sender.tab) {
        if (msg.action==='ojDisable') { await disableAuto(id); return reply(true); }
        if (msg.action!=='ojEnable') return reply(false);
        const config=await preferences();
        if(config.judge===false || (msg.platform==='希冀' && config.xiji===false)) return reply(false);
        const tab=await chrome.tabs.get(id);
        if (tab.incognito || !/^https?:/.test(tab.url)) return reply(false);
        const options={platform:msg.platform,origin:new URL(tab.url).origin};
        await disableAuto(id);
        await chrome.storage.session.set({[autoKey(id)]:options});
        try { await injectAuto(id,options); }
        catch { await disableAuto(id); return reply(false); }
      } else {
        const options=await autoRead(id);
        if (!options || sender.origin!==options.origin) return reply(false);
        if (msg.action==='ojBegin') options.pending=msg.pending;
        else if (msg.action==='ojFinished' && options.pending?.id===msg.id) delete options.pending;
        await chrome.storage.session.set({[autoKey(id)]:options});
      }
      reply(true);
    } catch { reply(false); }
  });
  return true;
});
