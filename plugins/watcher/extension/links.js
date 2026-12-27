// 只保留会话内的关联，桌宠拿不到 URL、窗口路径或网页正文。
let listener;
function stopListening() {
  listener?.abort();
  listener=undefined;
}
async function sessionId() {
  let {watchClient} = await chrome.storage.session.get('watchClient');
  if (!watchClient) {
    watchClient = crypto.randomUUID().replaceAll('-','');
    await chrome.storage.session.set({watchClient});
  }
  return watchClient;
}

async function rememberSource(key, source) {
  const {watchSources=[]} = await chrome.storage.session.get('watchSources');
  const list = watchSources.filter(item=>item.key!==key);
  list.unshift({key, ...source});
  await chrome.storage.session.set({watchSources:list.slice(0,128)});
  void listenForClicks();
}

async function locate(key) {
  const {watchSources=[]} = await chrome.storage.session.get('watchSources');
  const found = watchSources.find(s=>s.key===key);
  if (!found) return false;
  if (found.download !== undefined) {
    const [item] = await chrome.downloads.search({id:found.download});
    if (!item || item.incognito || item.state!=='complete' || item.exists===false) return false;
    await chrome.downloads.show(found.download);
  } else {
    const tab = await chrome.tabs.get(found.tab);
    if (!tab || tab.incognito || !found.documentId) return false;
    // 文档换页后拒绝激活，避免同一标签已经打开无关内容。
    const [frame] = await chrome.scripting.executeScript({
      target:{tabId:found.tab,documentIds:[found.documentId]},
      func: (id,path)=>{
        if (location.pathname!==path) return null;
        if (globalThis.petSelected?.id===id) {
          const node=globalThis.petSelected.ref.deref();
          if (node?.isConnected) {
            node.scrollIntoView({block:'center'});
            node.animate([{outline:'3px solid #d1844d'},{outline:'3px solid transparent'}],1800);
          }
        }
        return location.pathname;
      },args:[key.slice(4),found.path]
    });
    if (!frame || frame.documentId!==found.documentId || frame.result!==found.path) return false;
    await chrome.tabs.update(found.tab,{active:true});
    await chrome.windows.update(tab.windowId,{focused:true});
  }
  return true;
}

async function listenForClicks() {
  if (listener) return;
  const current=new AbortController();
  listener=current;
  try {
    const {token} = await chrome.storage.local.get('token');
    const {watchClient,watchSources} = await chrome.storage.session.get(['watchClient','watchSources']);
    if (!token || !watchClient || !watchSources?.length) return;
    const options={method:'POST',credentials:'omit',redirect:'error',
      headers:{Authorization:'Bearer '+token,'X-Pet-Client':watchClient}};
    const url='http://127.0.0.1:47831/watch/';
    while (!current.signal.aborted && (await chrome.storage.session.get('watchClient')).watchClient===watchClient &&
           (await chrome.storage.local.get('token')).token===token) {
      const timer=setTimeout(()=>current.abort(),23000);
      let msg;
      try {
        const res=await fetch(url+'next',{...options,signal:current.signal});
        if(res.status!==200) break;
        msg=await res.text();
      } finally { clearTimeout(timer); }

      if(!msg) continue;
      if(!/^[a-f0-9-]{36} (dl|web)-[a-zA-Z0-9_-]{1,64}$/.test(msg)) break;
      if (current.signal.aborted || (await chrome.storage.local.get('token')).token!==token ||
          (await chrome.storage.session.get('watchClient')).watchClient!==watchClient) break;
      const [ticket,key]=msg.split(' ');
      const ok=await locate(key).catch(()=>false);
      await fetch(url+'ack',{...options,signal:AbortSignal.timeout(2500),
        headers:{...options.headers,'X-Pet-Ticket':ticket,'X-Pet-Found':String(ok)}});
    }
  } catch { /* 桌宠退出后，下一次心跳或任务上报将重连。 */ }
  finally { if (listener===current) listener=undefined; }
}
