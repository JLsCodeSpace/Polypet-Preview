// activeTab 仅在用户开启后生效。每次真实点击提交时建立一份新基线。
(() => {
  const {platform, pending} = globalThis.petAutoOptions;
  delete globalThis.petAutoOptions;
  globalThis.stopPetAuto?.();
  globalThis.stopPetWatch?.();
  const judge = globalThis.petJudge;
  const selector = '#status,[role="status"],[data-verdict],[class*="verdict"],[class*="status"],[class*="result"],strong,span,b,td';
  const waiting = /^(pending|waiting|judging|running|compiling|in queue|queued|排队中|等待评测|等待判题|评测中|判题中|编译中|运行中|测试中)(?:\s*#?\d+(?:\/\d+|%)?)?[.。…]*$/i;
  let timer, task, baseline, tracked, previous, since, reported, lastSent, missing;
  function candidates() {
    const found = new Map();
    for (const node of document.querySelectorAll(selector)) {
      if (node.closest('form,input,textarea,select,button,pre,code,[contenteditable],tr,[role="row"],[class*="testcase"],[class*="test-case"],[class*="editor"]')
          || node.childElementCount > 3 || !node.getClientRects().length) continue;
      const text = node.innerText?.trim().replace(/\s+/g,' ');
      if (!text || text.length > 64) continue;
      const label = text.replace(/^(评测状态|状态|判题结果|评测结果|运行结果|Status|Verdict)\s*[:：]\s*/i,'');
      if (!waiting.test(label) && judge(text,platform)==='WATCHING') continue;
      // 同一标签嵌套多层时，仅保留最内层。
      for (const parent of found.keys()) if (parent.contains(node)) found.delete(parent);
      found.set(node,text);
    }
    return found;
  }
  const deliveries=new Map();
  function tell(status,text) {
    lastSent = Date.now();
    reported = text;
    chrome.runtime.sendMessage({action:'page',data:{id:task.id,name:platform+' · 自动评测',text,status}})
      .catch(()=>false);
  }
  // 每个终态保留独立快照，不让下一次提交或页面更新改写待重发的结果。
  async function deliver(data,attempt=0) {
    const ok=await chrome.runtime.sendMessage({action:'page',data}).catch(()=>false);
    if(!deliveries.has(data.id)) return;
    if(ok) {
      deliveries.delete(data.id);
      await chrome.runtime.sendMessage({action:'ojFinished',id:data.id}).catch(()=>{});
    } else if(attempt<3) {
      deliveries.set(data.id,setTimeout(()=>deliver(data,attempt+1),500*2**attempt));
    } else {
      deliveries.delete(data.id);
    }
  }
  function finish(status,text) {
    if (!task) return;
    clearInterval(timer);
    const data={id:task.id,name:platform+' · 自动评测',text,status};
    deliveries.set(data.id,null);
    void deliver(data);
    task=null;
  }
  function check() {
    if (!task) return;
    const now = Date.now();
    if (now-task.start > 600000) return finish('LOST','等待超时，请手动点选');
    const all = candidates();
    if (!tracked) {
      if (all.size>1) return finish("LOST","多个候选状态，请手动点选");
      const fresh = [...all].filter(([node,text]) =>
        baseline.get(node)!==text
        && judge(text,platform)==='WATCHING');
      if (fresh.length===1 && all.size===1) tracked=fresh[0][0];
      else if (now-task.start>30000) return finish('LOST','未定位唯一评测状态，请手动点选');
    }
    if (tracked && !tracked.isConnected) return finish('LOST','状态节点已替换，请手动点选');
    if (tracked && all.size>1) return finish("LOST","多个候选状态，请手动点选");
    const value=all.get(tracked);
    if (!value) {
      if (tracked && now-(missing ??= now)>8000) return finish('LOST','无法识别状态，请手动点选');
      previous=null;
    } else {
      missing=null;
      if (value!==previous) { previous=value; since=now; }
      const result=judge(value,platform);
      if (result!=='WATCHING' && now-since>=750) return finish(result,value);
      if (result==='WATCHING' && value!==reported) tell('WATCHING',value);
    }
    if (now-lastSent>=4000) tell('WATCHING',reported);
  }
  function begin(next, snapshot) {
    task=next;
    baseline=snapshot;
    tracked=previous=missing=null;
    tell('WATCHING','等待评测状态');
    timer=setInterval(check,400);
  }
  function click(event) {
    if (!event.isTrusted) return;
    const button=event.target.closest('button,[role="button"],input[type="submit"],a');
    if (!button || button.disabled || !/^(提交|提交代码|提交评测|提交答案|确认提交|提交程序|Submit(?: Code| Solution)?|开始模拟)$/i.test(
      (button.innerText || button.value || '').trim())) return;
    finish('STOPPED','已重新提交');
    const next={id:crypto.randomUUID(),start:Date.now()};
    chrome.runtime.sendMessage({action:'ojBegin',pending:next}).catch(()=>{});
    begin(next,candidates());
  }
  function stop() {
    finish('STOPPED','停止自动监看');
    for(const handle of deliveries.values()) if(handle!==null) clearTimeout(handle);
    deliveries.clear();
    clearInterval(timer);
    document.removeEventListener('click',click,true);
    chrome.runtime.onMessage.removeListener(message);
    delete globalThis.stopPetAuto;
  }
  function message(m,_,reply) {
    if (m.stop) { stop(); reply(true); }
  }
  globalThis.stopPetAuto=stop;
  chrome.runtime.onMessage.addListener(message);
  document.addEventListener('click',click,true);
  if (pending && Date.now()-pending.start<600000) begin(pending,new Map());
})();
