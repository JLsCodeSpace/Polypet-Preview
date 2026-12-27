const vm = require('node:vm');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const events = {}, frames = [];
let tick, time=0;
class Element {
  style={};
  innerText='Judging';
  isConnected=true;
  matches(){return false;}
  closest(){return null;}
  getClientRects(){return [1];}
  remove(){}
}
const document = {
  body:{append(){}},createElement:()=>new Element(),
  addEventListener:(k,fn)=>events[k]=fn, removeEventListener:k=>delete events[k]
};
const env = vm.createContext({document, HTMLElement:Element,window:document,crypto:require('node:crypto'),
  chrome:{runtime:{onMessage:{addListener(){},removeListener(){}},sendMessage:async m=>{frames.push(m.data);return true;}}},
  setInterval:fn=>{tick=fn;},clearInterval:()=>{tick=null;},Date:{now:()=>time}});
const run = () => vm.runInContext(fs.readFileSync(__dirname+'/extension/picker.js','utf8'),env);
const target=new Element();
const click=()=>events.click({target,isTrusted:true,preventDefault(){},stopImmediatePropagation(){}});
run();
target.closest=()=>true;
click();
assert.equal(frames.length,0);
target.closest=()=>null;
click();
assert.equal(frames[0].status,'WATCHING');
target.innerText='Accepted';
tick();
time=900;
tick();
assert.equal(frames.at(-1).text,'Accepted');
assert.equal(frames.at(-1).status,'CHANGED');
assert.equal(tick,null);
run();click();
target.isConnected=false;
tick();
assert.equal(frames.at(-1).status,'LOST');
console.log('picker simulation passed');
vm.runInContext(fs.readFileSync(__dirname+'/extension/judge.js','utf8'),env);
for (const [mode,result,status] of [
  ['Accoding','Accepted','ACCEPTED'], ['Accoding','Wrong Answer on test 3','REJECTED'],
  ['希冀','评测结果：测试点全部通过','ACCEPTED'], ['希冀','编译错误','REJECTED'],
  ['洛谷','PC','PARTIAL'], ['洛谷','UKE','JUDGE_ERROR'], ['洛谷','Time Limit Exceeded','REJECTED']
]) {
  env.petMode=mode;
  target.isConnected=true;
  target.innerText='Pending';
  run(); click();
  for (const state of ['Judging...', '', '评测中 3/10', 'Not Accepted', '100', result]) {
    target.innerText=state;
    tick(); time+=1000; tick();
    assert.equal(frames.at(-1).status, state===result ? status : 'WATCHING',state);
  }
  assert.equal(tick,null);
}
console.log('OJ simulation passed');
