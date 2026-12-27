// 只在已授权的两个站点启用。判定依据是表格记录或详情页的总状态，绝不扫描代码区。
globalThis.petSites = (() => {
  const hosts = {'accoding.buaa.edu.cn':'Accoding','www.luogu.com.cn':'洛谷'};
  const routes = path => ({
    problem:path.match(/^\/problem\/([\w-]+)(?:\/(?:index|submission))?\/?$/)?.[1],
    record:path.match(/^\/record\/(\d+)\/?$/)?.[1]
  });
  function verdict(raw,site) {
    const text=raw?.trim().replace(/\s+/g,' ');
    if (!text || text.length>64) return null;
    if (/^(?:pending|waiting|judging|running|compiling|in queue|queued|排队中|等待评测|评测中|编译中|运行中|测试中)(?:\s*#?\d+(?:\/\d+|%)?)?[.。…]*$/i.test(text))
      return {status:'WATCHING',text};
    const status=globalThis.petJudge(text,site);
    return status==='WATCHING' ? null : {status,text};
  }
  function recent(time,start,now,strict) {
    const stamp=String(time).trim();
    const absolute=/^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d$/.test(stamp);
    if(absolute) {
      const delta=Date.parse(stamp.replace(' ','T')+'+08:00')-start;
      // Accoding 的绝对时间只精确到秒，允许点击所在的同一秒。
      return delta>=(strict ? -(start%1000) : -3000) && delta<=90000;
    }
    if (/^(刚刚|刚才|几秒前|不到一分钟前)$/.test(stamp)) return now-start<60000;
    const rel=stamp.replace(/\s/g,'').match(/^(\d+)\s*(秒|分钟?)前$/);
    if (!rel) return false;
    const unit=rel[2]==='秒'?1000:60000;
    const delta=now-start-Number(rel[1])*unit;
    return delta>=(strict ? 0 : -3000) && delta<unit+90000;
  }
  function match(task,rows,now,firstSeen) {
    const matches=rows.filter(r=>{
      if(!r.user || r.user!==task.user || r.problem!==task.problem || !/^\d+$/.test(r.id)) return false;
      if(task.record) return r.id===task.record;
      const stamp=firstSeen?.get(r.id);
      return Number(r.id)>task.floor && recent(stamp?.time ?? r.time,task.start,stamp?.at ?? now,!!firstSeen);
    });
    return matches.length===1 ? matches[0] : null;
  }
  const uid = a=>a?.pathname?.match(/^\/user\/(\d+)(?:\/index)?\/?$/)?.[1];
  function owner(site) {
    if(site==='Accoding') return uid(document.querySelector('#informationpage'));
    const links=[...document.querySelectorAll('a[href*="/user/"]')];
    return uid(links.find(a=>a.textContent.trim()==='个人中心' || a.querySelector('img[alt="User Avatar"]')))
      || links.map(a=>a.pathname.match(/^\/user\/(\d+)\/practice$/)?.[1]).find(Boolean);
  }
  function accRows(problem) {
    return [...document.querySelectorAll('[id^="submission_id"]')].map(cell=>{
      const row=cell.closest('tr');
      return {problem,id:cell.textContent.trim(),score:row?.querySelector('[id^="submission_score"]')?.innerText?.trim(),user:uid(row?.querySelector('a[href*="/user/"]')),
        time:row?.cells?.[row.cells.length-1]?.querySelector?.('[title]')?.title?.match(/^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d$/)?.[0] || row?.cells?.[row.cells.length-1]?.innerText,
        result:row?.querySelector('[id^="submission_result"]')?.innerText};
    });
  }
  function luoguRows(record) {
    const main=document.querySelector('main,[role="main"]') || document.body;
    const problem=main.querySelector('a[href*="/problem/"]');
    const user=[...main.querySelectorAll('a[href*="/user/"]')].find(a=>uid(a) && a.innerText.trim() && a.innerText.trim()!=='个人中心');
    const labels=[...main.querySelectorAll('span,div,dt,th,p,strong,label,b')].filter(el=>
      !el.childElementCount && !el.closest('pre,code,[contenteditable],.monaco-editor') && /^(评测状态|提交时间|评测分数)$/.test(el.innerText?.trim()));
    function field(name) {
      let el=labels.find(l=>l.innerText.trim()===name);
      for(let i=0;el && i<3;i++,el=el.parentElement) {
        const value=el.nextElementSibling?.innerText?.trim();
        if(value && value.length<=64 && !/评测状态|评测分数|提交时间/.test(value)) return value;
      }
      return '';
    }
    return [{id:record,problem:routes(problem?.pathname || '').problem,user:uid(user),
      time:field('提交时间'),result:field('评测状态'),score:field('评测分数')}];
  }
  return {hosts,routes,owner,match,verdict,accRows,luoguRows};
})();
