"""在两个终端分别运行 pet.cmd python plugins/watcher/demo.py 和另一个任务，观察并行进度。"""
import time

for epoch in range(1, 13):
    print(f"Epoch {epoch}/12 loss: {1.2/epoch:.3f}", flush=True)
    time.sleep(1)
