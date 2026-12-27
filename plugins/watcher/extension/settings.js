// 浏览器本地缓存只用于服务工作线程唤醒。桌宠是开关的唯一来源。
async function preferences() {
  return (await chrome.storage.local.get('policy')).policy || {};
}
async function allowed(host) {
  return chrome.permissions.contains({origins:['https://'+host+'/*']});
}
async function exchange(token, offline=false) {
  const [acc,luo]=await Promise.all(Object.keys(siteHosts).map(allowed));
  const browser=offline?'offline':/Edg\//.test(navigator.userAgent)?'Edge':'Chromium';
  const response=await fetch('http://127.0.0.1:47831/watch/settings',{
    method:'POST',redirect:'error',credentials:'omit',signal:AbortSignal.timeout(2500),
    headers:{Authorization:'Bearer '+token,'X-Pet-Browser':browser,'X-Pet-Sites':Number(acc)+String(Number(luo))}
  });
  if(!response.ok) throw Error('请确认桌宠版本和配对码');
  if(offline) return;
  const policy=await response.json();
  if(!['downloads','accoding','luogu','judge','xiji'].every(k=>typeof policy[k]==='boolean'))
    throw Error('设置格式错误');
  const before=await preferences();
  await chrome.storage.local.set({policy});
  for(const host of Object.keys(siteHosts)) {
    const on=host.startsWith('www.')?luo && policy.luogu:acc && policy.accoding;
    const registered=await chrome.scripting.getRegisteredContentScripts({ids:[registration(host)]});
    if(on!==!!registered.length) await siteToggle(host,on,false);
  }
  if(!policy.judge || !policy.xiji || !policy.accoding || !policy.luogu) {
    const entries=await chrome.storage.session.get(null);
    for(const [key,opts] of Object.entries(entries)) {
      const field={'Accoding':'accoding','洛谷':'luogu','希冀':'xiji'}[opts?.platform];
      if(key.startsWith('oj-tab-') && (!policy.judge || policy[field]===false)) await disableAuto(Number(key.slice(7)));
    }
  }
  if(!policy.downloads) await stopTracking();
  else if(before.downloads===false) await resume();
}
async function refreshSettings() {
  const {token}=await chrome.storage.local.get('token');
  if(!token) return false;
  if (!await chrome.alarms.get('pet-settings')) await chrome.alarms.create('pet-settings',{periodInMinutes:1});
  await exchange(token);
  if (typeof listenForClicks==='function') void listenForClicks();
  return true;
}
chrome.alarms.onAlarm.addListener(alarm=>{
  if(alarm.name==='pet-settings') enqueue(refreshSettings);
});
