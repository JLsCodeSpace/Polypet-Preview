// 一次性策略。只匹配独立状态标签，避免把 Not Accepted、题目名称等误判为通过。
globalThis.petJudge = (value, platform) => {
  const label = value.replace(/^(?:评测结果|评测状态|判题结果|运行结果|状态|Verdict|Status)\s*[:：]\s*/i,"").trim().replace(/\s+/g,' ').replace(/[.。…]+$/u,'').trim();
  if (platform === "希冀" && /^(?:测试点)?全部通过$/.test(label)) return "ACCEPTED";
  if (platform === "洛谷" && /^(?:PC|Partially Correct|部分正确)$/i.test(label)) return "PARTIAL";
  if (/^(?:UKE|Unknown Error|System Error|Judge Error|评测机错误|系统错误|未知错误)$/i.test(label)) return "JUDGE_ERROR";
  const suffix = '(?:\\s+(?:on (?:pre)?test\\s*#?\\d+|#\\d+)|\\s*[（(]\\d+(?:\\.\\d+)?(?:\\s*(?:ms|分|pts))?[)）])?';
  const rules = [
    ['ACCEPTED', 'AC|Accept|Accepted|答案正确|正确|通过|已通过|全部通过'],
    ['PARTIAL', 'PC|部分通过|部分正确|Partial Credit|Partially Correct'],
    ['REJECTED', 'Unaccepted|WA|Wrong Answer|答案错误|回答错误|解答错误|未通过|不通过'],
    ['REJECTED', 'TLE|Time Limit Exceeded|超时|运行超时|时间超限|超出时间限制'],
    ['REJECTED', 'MLE|Memory Limit Exceeded|内存超限|超出内存限制'],
    ['REJECTED', 'RE|Runtime Error|运行错误|运行时错误|运行时异常'],
    ['REJECTED', 'CE|Compil(?:ation|e) Error|编译错误|编译失败'],
    ['REJECTED', 'PE|Presentation Error|格式错误|OLE|Output Limit Exceeded|输出超限|输出超过限制']
  ];
  for (const [status, pattern] of rules) {
    if (new RegExp('^(?:'+pattern+')'+suffix+'$','i').test(label)) return status;
  }
  return 'WATCHING';
};
