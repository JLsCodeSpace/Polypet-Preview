// 仅在用户点击扩展后注入当前标签。每页只跟踪一次变化，不读取表单字段。
(() => {
  globalThis.stopPetWatch?.();
  const platform = globalThis.petMode;
  const classify = globalThis.petJudge;
  delete globalThis.petMode;
  const id = crypto.randomUUID();
  let selected, initial, timer, last, changedAt, finished = false;
  const hint = document.createElement('div');
  hint.textContent = platform ? platform + ' · 点选本次提交的总状态，Esc 取消' : '百态  ·  点击要监看的短文字，Esc 取消';
  hint.style.cssText = 'position:fixed;top:16px;left:12%;background:#50428b;color:white;padding:12px 18px;border-radius:10px;z-index:2147483647;pointer-events:none';
  const border = document.createElement('div');
  border.style.cssText = 'position:fixed;outline:2px solid #8166e5;pointer-events:none;z-index:2147483646';
  document.body.append(hint,border);
  function text(el) {
    if (!(el instanceof HTMLElement) || el.closest('input,textarea,select,[contenteditable],form') ||
        el.matches('html,body') || !el.getClientRects().length) return '';
    const value = el.innerText?.trim().replace(/\s+/g,' ');
    return value && value.length <= 100 ? value : '';
  }
  function hover(e) {
    const rect = e.target.getBoundingClientRect();
    Object.assign(border.style, {left:rect.left+'px',top:rect.top+'px',width:rect.width+'px',height:rect.height+'px'});
  }
  function emit(status, value) {
    chrome.runtime.sendMessage({action:'page',data:{id,name:platform ? platform + ' · 评测' : '选中文字',text:value,status}})
      .then(ok => { if (!ok) end(); }).catch(() => end());
  }
  function detach() {
    hint.remove(); border.remove();
    document.removeEventListener('mousemove',hover,true);
    document.removeEventListener('click',pick,true);
  }
  function end(status,value) {
    if (finished) return;
    finished = true;
    clearInterval(timer);
    detach();
    document.removeEventListener('keydown',escape,true);
    window.removeEventListener('pagehide',stop);
    chrome.runtime.onMessage.removeListener(message);
    delete globalThis.stopPetWatch;
    if (selected && status) emit(status,value || initial);
  }
  function stop() { end('STOPPED'); }
  function escape(e) { if (e.key === 'Escape') stop(); }
  function message(m,_,reply) { if (m.stop) { stop(); reply(true); } }
  function pick(e) {
    if (!e.isTrusted) return;
    e.preventDefault(); e.stopImmediatePropagation();
    initial = text(e.target);
    if (!initial) {
      hint.textContent = '请选择非表单的短文字（1 至 100 字）';
      return;
    }
    selected = e.target;
    globalThis.petSelected={id,ref:new WeakRef(selected)};
    detach();
    emit('WATCHING',initial);
    let reported = initial;
    let heartbeat = Date.now();
    timer = setInterval(() => {
      if (!selected.isConnected) return end('LOST');
      const current = text(selected);
      if (current !== last) { last = current; changedAt = Date.now(); }
      if (platform && Date.now()-changedAt >= 750) {
        if (!current && Date.now()-changedAt >= 8000) return end("LOST");
        const verdict = classify(current,platform);
        if (verdict !== "WATCHING") return end(verdict,current);
        if (current && current !== reported) {
          reported = current;
          emit("WATCHING",current);
          heartbeat = Date.now();
        }
      }
      if (!platform && current !== initial && Date.now()-changedAt >= 750) {
        return current ? end('CHANGED',current) : end('LOST');
      }
      if (Date.now()-heartbeat >= 4000) { emit('WATCHING',reported); heartbeat=Date.now(); }
    },400);
  }
  globalThis.stopPetWatch = stop;
  chrome.runtime.onMessage.addListener(message);
  window.addEventListener('pagehide',stop);
  document.addEventListener('keydown',escape,true);
  document.addEventListener('mousemove',hover,true);
  document.addEventListener('click',pick,true);
})();
