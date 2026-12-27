// 站点级订阅。跳转后重新取会话，绑定序号后允许网站重建 DOM 节点。
(() => {
  if(globalThis.stopPetSite) return;
  const api=globalThis.petSites, site=api.hosts[location.hostname];
  if (!site) return;
  let busy=false,lastClick=0,lastPath='',timer,stopped=false;
  const request=msg=>chrome.runtime.sendMessage(msg);
  function click(event) {
    if(!event.isTrusted) return;
    const button=event.target.closest('button,input[type="submit"],[role="button"]');
    const label=(button?.innerText || button?.value || '').replace(/\s/g,'');
    if(!button || button.disabled || label!==(site==='Accoding'?'确认提交':'提交评测')) return;
    const {problem}=api.routes(location.pathname);
    if(!problem || Date.now()-lastClick<1000) return;
    lastClick=Date.now();
    const user=api.owner(site);
    const floor=site==='Accoding'?Math.max(0,...api.accRows(problem).map(r=>Number(r.id)||0)):0;
    request({action:'siteStart',problem,user,floor,clickedAt:lastClick}).catch(()=>{});
  }
  // 同一页的各次提交独立计时，切换候选记录后重新确认稳定性。
  const observations=new Map();
  const accoding=site==='Accoding';
  let tasks=[],heartbeat=0,previousPage;
  async function inspect(task,rows,now) {
    let state=observations.get(task.id);
    if(!state) {
      state={sent:0,firstSeen:new Map()};
      observations.set(task.id,state);
    }
    if(accoding && !task.record) {
      // 首屏的「刚刚」无法证明是本次提交。用序号基线、精确时间或后续新增行确认。
      state.floor ??= Math.max(task.floor,previousPage?.time<task.start ? previousPage.max : 0);
      state.firstPage ??= Math.max(0,...rows.map(r=>Number(r.id)||0));
      rows=rows.filter(row=>{
        if(row.user!==task.user || task.assigned.includes(row.id) || Number(row.id)<=state.floor) return false;
        // 固定首次观察的时间，静止页面上的「几秒前」不会随着轮询变成新记录。
        if(row.time && !state.firstSeen.has(row.id)) state.firstSeen.set(row.id,{time:row.time,at:now});
        const precise=/^\d{4}-\d\d-\d\d /.test(row.time);
        return precise || state.floor>0 || Number(row.id)>state.firstPage ||
          api.verdict(row.result,site)?.status==='WATCHING';
      });
    }
    const row=api.match(task,rows,now,accoding ? state.firstSeen : null);
    const result=row && api.verdict(row.result,site);
    if(!result) {
      state.stable=null;
      if(now-task.start>30000 && !task.record && now-state.sent>=30000) {
        state.sent=now;
        await request({action:'siteHint',id:task.id});
      }
      return;
    }
    const signature=row.id+':'+result.text;
    if(signature!==state.stable) {state.stable=signature; state.changed=now; return;}
    if(now-state.changed<700) return;
    if(result.status==='WATCHING' && task.record===row.id && task.text===result.text && now-state.sent<4000) return;
    if(result.status!=='WATCHING' && /^\d+(?:\.\d+)?$/.test(row.score)) result.text+=' · '+row.score+' 分';
    const ok=await request({action:'siteResult',id:task.id,record:row.id,...result});
    if(!ok) return;
    state.sent=now;
    Object.assign(task,{record:row.id,text:result.text,done:result.status!=='WATCHING'});
  }
  async function poll() {
    if(busy || stopped) return;
    busy=true;
    try {
      const {problem,record}=api.routes(location.pathname);
      if(accoding ? !problem || !/\/submission\/?$/.test(location.pathname) : !record) return;
      const now=Date.now();
      const refresh=lastPath!==location.pathname || now-heartbeat>=4500;
      if(refresh) {
        if(lastPath!==location.pathname) {
          observations.clear();
          previousPage=null;
        }
        lastPath=location.pathname;
        const reply=await request({action:'siteGet',problem,record,
          detailProblem:record ? api.luoguRows(record)[0].problem : undefined});
        heartbeat=now;
        tasks=Array.isArray(reply)?reply:reply?[reply]:[];
        for(const id of observations.keys()) if(!tasks.some(t=>t.id===id)) observations.delete(id);
      }
      if(stopped || (!tasks.length && (!accoding || !refresh))) return;
      const rows=accoding?api.accRows(problem):api.luoguRows(record);
      for(const task of tasks) {
        if(!task.done && !stopped) await inspect(task,rows,now);
      }
      if(accoding) previousPage={time:now,max:Math.max(0,...rows.map(r=>Number(r.id)||0))};
    } catch { tasks=[]; }
    finally {busy=false;}
  }
  function stop() {
    stopped=true;
    clearInterval(timer);
    document.removeEventListener('click',click,true);
    chrome.runtime.onMessage.removeListener(message);
    delete globalThis.stopPetSite;
  }
  function message(msg) { if(msg.siteStop) stop(); }
  globalThis.stopPetSite=stop;
  chrome.runtime.onMessage.addListener(message);
  document.addEventListener('click',click,true);
  timer=setInterval(poll,1200);
  poll();
})();
