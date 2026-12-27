// 只取基础文件名，完整路径、网址、来源页均不进入请求。
function snapshot(item) {
  if (item.incognito) return null;
  const name = item.filename?.split(/[\\/]/).pop() || '正在获取文件名';
  const state = item.state === 'complete' ? 'COMPLETE'
    : item.state === 'interrupted' ? (item.error === 'USER_CANCELED' ? 'CANCELLED' : 'INTERRUPTED')
    : item.paused ? 'PAUSED' : 'ACTIVE';
  return {name, received: item.bytesReceived, total: item.totalBytes, state};
}
