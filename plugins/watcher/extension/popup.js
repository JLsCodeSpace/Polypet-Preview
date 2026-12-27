const $=id=>document.getElementById(id);
const message=$('message'), platform=$('platform');
const origins=['https://accoding.buaa.edu.cn/*','https://www.luogu.com.cn/*'];
async function display() {
  const {token,policy}=await chrome.storage.local.get(['token','policy']);
  $('setup').hidden=!!token;
  $('linked').hidden=$('manual').hidden=!token;
  $('state').textContent=token?'已配对':'浏览器配对';
  const [a,b]=await Promise.all(origins.map(origin=>chrome.permissions.contains({origins:[origin]})));
  $('sites').textContent='Accoding '+(a?'已授权':'未授权')+' · 洛谷 '+(b?'已授权':'未授权');
  $('grant').hidden=a&&b;
  const [tab]=await chrome.tabs.query({active:true,currentWindow:true});
  const url=new URL(tab.url||'about:blank');
  platform.value=url.hostname==='www.luogu.com.cn'?'洛谷':url.hostname==='accoding.buaa.edu.cn'?'Accoding':'希冀';
  $('auto').hidden=origins.includes(url.origin+'/*') || policy?.judge===false;
  if (!$('auto').hidden) $('cancel').textContent='停止本页监看';
}
display();
for(const action of ['pair','grant','off','sync']) {
  $(action).onclick=async()=>{
    try {
      const token=$('key').value.trim();
      if(action==='pair' && !/^[a-f0-9-]{36}$/.test(token)) {
        message.textContent='请粘贴完整配对码';
        return;
      }
      if(action==='grant' || (action==='pair' && $('both').checked)) {
        const granted=await chrome.permissions.request({origins});
        if(!granted && action==='grant') {message.textContent='未授权，仍可使用手动点选';return;}
      }
      message.textContent=await chrome.runtime.sendMessage({action:action==='grant'?'sync':action,token});
      $('key').value='';
      await display();
    } catch { message.textContent='请检查扩展权限和桌宠连接'; }
  };
}
for (const action of ["pick","cancel","judge","auto"]) {
  document.getElementById(action).onclick = async () => {
    try {
      const [tab] = await chrome.tabs.query({active:true,currentWindow:true});
      if (!(await chrome.storage.local.get("token")).token) throw Error("请先连接桌宠");
      const cfg= (await chrome.storage.local.get("policy")).policy;
      const site=platform.value==="洛谷"?"luogu":platform.value==="希冀"?"xiji":"accoding";
      if (["auto","judge"].includes(action) && (cfg?.judge===false || cfg?.[site]===false)) {
        message.textContent="请先在桌宠设置开启该评测监测";
        return;
      }
      if (action === "auto") {
        const ok=await chrome.runtime.sendMessage({action:"ojEnable",tabId:tab.id,platform:platform.value});
        document.querySelector("#mode").textContent=ok ? "已开启，直接在本页提交即可。点击停止本页监看可关闭。" : "无法开启，请切换到普通网页";
      } else if (action === "cancel") {
        await chrome.runtime.sendMessage({action:"ojDisable",tabId:tab.id});
        if(!document.querySelector('#auto').hidden) document.querySelector("#mode").textContent="自动监测已关闭";
        message.textContent = "已停止本页监看";
      } else {
        await chrome.runtime.sendMessage({action:"ojDisable",tabId:tab.id});
        const target = {tabId:tab.id};
        await chrome.scripting.executeScript({target,
          func: mode => { globalThis.petMode = mode; },
          args:[action === "judge" ? platform.value : null]});
        await chrome.scripting.executeScript({target, files:["judge.js","picker.js"]});
        window.close();
      }
    } catch(e) { message.textContent = e.message === "请先连接桌宠" ? e.message : "请在普通网页使用，或检查本页是否正在监看"; }
  };
}
