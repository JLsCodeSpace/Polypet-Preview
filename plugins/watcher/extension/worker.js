importScripts('model.js');
importScripts('links.js');
importScripts('auto-worker.js');
importScripts('site-worker.js');
importScripts('settings.js');

async function send(token, data, page=false, sender) {
  const headers={Authorization:'Bearer '+token,'Content-Type':'application/json'};
  if (data && (page ? sender?.documentId : data.state==='COMPLETE')) {
    const client=await sessionId();
    headers['X-Pet-Client']=client;
    if (!page) data={...data,id:client+'-'+data.id};
    await rememberSource((page?'web-':'dl-')+data.id, page
        ? {tab:sender.tab.id,documentId:sender.documentId,path:new URL(sender.url).pathname}
        : {download:Number(data.id.slice(33))});
  } else if (data && !page) data={...data,id:(await sessionId())+'-'+data.id};
  const response = await fetch('http://127.0.0.1:47831/watch' + (data ? (page ? '/page' : '') : '/pair'), {
    method: 'POST', redirect: 'error', credentials: 'omit', signal: AbortSignal.timeout(2500),
    headers,
    body: data ? JSON.stringify(data) : ''
  });
  if (response.status !== 204) throw new Error('无法配对');
}

// 串行处理创建、轮询和结束事件，避免迟到的进度覆盖完成状态。
let queue = Promise.resolve();
let timer;
function enqueue(job) {
  queue = queue.then(job).catch(() => {});
  return queue;
}


async function sync(newId) {
  clearTimeout(timer);
  const {token} = await chrome.storage.local.get("token");
  if (!token || (await preferences()).downloads===false) return stopTracking();
  const {ids = []} = await chrome.storage.session.get("ids");
  if (newId !== undefined && !ids.includes(newId)) ids.push(newId);
  const pending = [];
  for (const id of ids) {
    try {
      const [item] = await chrome.downloads.search({id});
      const data = item && snapshot(item);
      if (!data) continue;
      await send(token, {...data, id:String(id)});
      if (item.state === "in_progress") pending.push(id);
    } catch {
      pending.push(id);
    }
  }
  await chrome.storage.session.set({ids:pending});
  if (pending.length) timer = setTimeout(() => enqueue(() => sync()), 1000);
  else await chrome.alarms.clear("watch");
}

async function stopTracking() {
  clearTimeout(timer);
  await chrome.storage.session.remove("ids");
  await chrome.alarms.clear("watch");
}

async function track(id) {
  if((await preferences()).downloads===false) return;
  await chrome.alarms.create("watch", {periodInMinutes:1});
  await sync(id);
}

chrome.downloads.onCreated.addListener(item => {
  if (!item.incognito) enqueue(async () => {
    if ((await chrome.storage.local.get("token")).token) await track(item.id);
  });
});
chrome.downloads.onChanged.addListener(delta => enqueue(async () => {
  if ((await chrome.storage.session.get("ids")).ids?.includes(delta.id)) await sync();
  else if (delta.state?.current === "in_progress" && (await chrome.storage.local.get("token")).token)
    await track(delta.id);
}));
chrome.alarms.onAlarm.addListener(a => {if(a.name==='watch') enqueue(() => sync());});

async function resume() {
  if((await preferences()).downloads===false) return;
  if (!(await chrome.storage.local.get("token")).token) return;
  const items = await chrome.downloads.search({state:"in_progress"});
  const {ids=[]} = await chrome.storage.session.get("ids");
  const all = [...new Set([...ids,...items.filter(i => !i.incognito).map(i => i.id)])];
  await chrome.storage.session.set({ids:all});
  if (all.length) await track();
}
function wake() { enqueue(refreshSettings); enqueue(resume); }
chrome.runtime.onStartup.addListener(wake);
chrome.runtime.onInstalled.addListener(wake);

async function configure({action, token}) {
  if(action==='sync') return await refreshSettings() ? '设置已同步' : '请先配对';
  if (action === 'off') {
    const last=(await chrome.storage.local.get('token')).token;
    if(last) await exchange(last,true).catch(()=>{});
    await chrome.alarms.clear('pet-settings');
    for (const host of Object.keys(siteHosts)) {
      if (await chrome.permissions.contains({origins:['https://'+host+'/*']})) await siteToggle(host,false);
    }
    stopListening();
    await chrome.storage.local.remove('token');
    await chrome.storage.session.remove('watchSources');
    await chrome.storage.session.remove('watchClient');
    await chrome.storage.local.remove('policy');
    await stopTracking();
    for (const key of Object.keys(await chrome.storage.session.get(null))) {
      if (key.startsWith('oj-tab-')) await disableAuto(Number(key.slice(7)));
    }
    return '已停止同步';
  }
  if (!/^[a-f0-9-]{36}$/.test(token)) return '请粘贴完整配对码';
  await send(token);
  if ((await chrome.storage.local.get('token')).token!==token) {
    stopListening();
    await chrome.storage.session.remove('watchSources');
    await chrome.storage.session.remove('watchClient');
  }
  await chrome.storage.local.set({token});
  await refreshSettings();
  await stopTracking();
  await resume();
  return '连接成功，可以开始下载了';
}
chrome.runtime.onMessage.addListener((request, sender, reply) => {
  if (request.action?.startsWith("oj") || request.action?.startsWith("site")) return false;
  if (sender.tab && request.action !== "page") return false;
  if (request.action === "page") {
    if (!sender.tab || sender.tab.incognito) return false;
    enqueue(async () => {
      const {token} = await chrome.storage.local.get("token");
      if (!token) return reply(false);
      const policy=await preferences();
      const name=request.data?.name || '';
      for(const [label,field] of [['Accoding','accoding'],['洛谷','luogu'],['希冀','xiji']]) {
        if(name.startsWith(label+' ·') && (policy.judge===false || policy[field]===false)) return reply(false);
      }
      try { await send(token,request.data,true,sender); reply(true); } catch { reply(false); }
    });
    return true;
  }
  enqueue(async () => {
    try { reply(await configure(request)); }
    catch { reply('同步失败，请检查桌宠版本、运行状态和配对码'); }
  });
  return true;
});
