"""为当前终端的任务提供可选桌宠监看。命令只在本机终端执行。"""
import http.client
from decimal import Decimal, InvalidOperation
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import threading
import time
import uuid

PORT = 47831
KEY = Path(__file__).resolve().parents[2] / ".polypet-dev/data/watcher/pair.key"
PHASES = {
    "Collecting ": "COLLECTING",
    "Processing ": "COLLECTING",
    "Downloading ": "DOWNLOADING",
    "Using cached ": "CACHED",
    "Building wheel ": "BUILDING",
    "Installing build dependencies": "BUILDING",
    "Installing collected packages": "INSTALLING",
    "Requirement already satisfied:": "SATISFIED",
}

PYTHON = {"python", "python.exe", "python3", "python3.exe", "py", "py.exe"}
EPOCH = re.compile(r"\bEpoch\s*(?:[:=]\s*)?\[?\s*([0-9]{1,8})\s*/\s*([1-9][0-9]{0,7})\b", re.I)
LOSS = re.compile(r"\bloss\s*[:=]\s*([+]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:e[+-]?[0-9]+)?)(?![\w.])", re.I)


def loss_value(line):
    """转成接收端支持的十进制小数。无法表示时只上报轮次，避免截断指数或伪造零值。"""
    match = LOSS.search(line)
    if not match or len(match[1]) > 64:
        return None
    try:
        value = Decimal(match[1])
        if not value:
            return "0"
        if not -16 <= value.adjusted() < 16:
            return None
        return format(value, ".16f").rstrip("0").rstrip(".")
    except InvalidOperation:
        return None


def plan(args):
    """跟随激活的 Python 环境。只显示安全的命令名或单个简单包名。"""
    if args[:2] == ["pip", "install"]:
        args = [sys.executable, "-m", "pip", *args[1:]]
    name = Path(args[0]).name
    tool = re.sub(r"\.(cmd|exe|bat)$", "", name.lower())
    if tool in ("mvn", "mvnw", "gradle", "gradlew", "npm"):
        args = [shutil.which(args[0]) or args[0], *args[1:]]
    offset = 0
    if name.lower() in PYTHON and args[1:4] == ["-m", "pip", "install"]:
        offset = 4
    elif tool == "pip" and args[1:2] == ["install"]:
        offset = 2
    if offset:
        label = "pip install"
        if len(args) > offset and re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_.-]{0,55}", args[offset]):
            label += " " + args[offset]
        return args, label, True
    if (tool == "git" and args[1:2] == ["clone"]) or (tool == "npm" and args[1:2] in (["ci"], ["install"])):
        return args, tool + " " + args[1], False
    if tool in ("gradle", "gradlew", "ffmpeg"):
        return args, tool, False
    return args, name if re.fullmatch(r"[a-zA-Z0-9_.+-]{1,70}", name) else "CMD", False


def timestamp(line, prefix):
    match = re.search(prefix + r"\s*(\d{2,4}):([0-5]\d):([0-5]\d)(?:\.(\d+))?", line)
    if match:
        return int(match[1])*3600 + int(match[2])*60 + int(match[3])


class Reporter:
    """上报与命令执行解耦。失联时仍允许命令运行，输出和参数不进入 HTTP。"""
    def __init__(self, name):
        self.name = name
        self.id = uuid.uuid4().hex
        self.metric = None
        self.duration = None
        self.start = time.monotonic()
        self.phase = "RUNNING"
        self.stop = threading.Event()
        self.changed = threading.Event()
        self.last_phase = None
        self.online = False
        self.worker = threading.Thread(target=self.loop, daemon=True)

    def observe(self, line):
        clean = re.sub(r"\x1b\[[0-9;]*m", "", line)
        if self.name == "ffmpeg":
            if not self.duration:
                self.duration = timestamp(clean, "Duration:")
            elapsed = timestamp(clean, "time=")
            if self.duration and elapsed is not None and elapsed <= self.duration:
                self.phase = "ENCODING"
                self.metric = f"{elapsed}/{self.duration}"
                self.changed.set()
            return
        if self.name == "git clone":
            phase = re.search(r"(Receiving objects|Resolving deltas):\s*\d+%\s*\((\d{1,8})/([1-9]\d{0,7})\)", clean)
            if phase and int(phase[2]) <= int(phase[3]):
                self.phase = "RECEIVING" if phase[1] == "Receiving objects" else "RESOLVING"
                self.metric = phase[2] + "/" + phase[3]
                self.changed.set()
            return
        if self.name in {"gradle", "gradlew", "npm install", "npm ci"}:
            if clean.lstrip().startswith("> Task "):
                self.phase = "BUILDING"
            elif clean.lstrip().startswith(("npm http fetch ", "npm info fetch ")):
                self.phase = "DOWNLOADING"
            elif clean.lstrip().startswith(("added ", "npm info run ")):
                self.phase = "INSTALLING"
            else:
                return
            self.changed.set()
            return
        epoch = EPOCH.search(clean) if self.name.lower() in PYTHON else None
        module = re.search(r"\[INFO\]\s+Building .*\[([0-9]{1,8})/([1-9][0-9]{0,7})\]", clean) if self.name.lower().startswith("mvn") else None
        if epoch or module:
            current, total = (epoch or module).groups()
            if int(current) > int(total):
                return
            metric = current + "/" + total
            loss = loss_value(clean) if epoch else None
            if loss is not None:
                metric += " loss " + loss
            self.metric = metric
            self.phase = "BUILDING" if module else "RUNNING"
            self.changed.set()
            return
        if not self.name.startswith("pip install"):
            return
        for prefix, phase in PHASES.items():
            if clean.lstrip().startswith(prefix):
                if phase != self.phase:
                    self.phase = phase
                    self.changed.set()
                break

    def send(self, phase, code=None):
        conn = http.client.HTTPConnection("127.0.0.1", PORT, timeout=0.5)
        try:
            token = KEY.read_text(encoding="ascii").strip()
            payload = dict(id=self.id, metric=self.metric, name=self.name, phase=phase, seconds=int(time.monotonic()-self.start), code=code)
            conn.request("POST", "/watch/command", json.dumps(payload),
                         {"Authorization": "Bearer " + token, "Content-Type": "application/json"})
            self.online = conn.getresponse().status == 204
            self.last_phase = phase
        except (OSError, ValueError, http.client.HTTPException):
            self.online = False
        finally:
            conn.close()

    def loop(self):
        while True:
            self.changed.clear()
            self.send(self.phase)
            if self.stop.is_set():
                break
            self.changed.wait(3)
            if self.stop.wait(0.1):
                break

    def finish(self, code, cancelled):
        self.stop.set()
        self.changed.set()
        self.worker.join()
        if self.last_phase != self.phase:
            self.send(self.phase)
        self.send("CANCELLED" if cancelled else "SUCCESS" if code == 0 else "FAILED", code)
        if not self.online:
            print("[pet] 桌宠未连接，命令结果请查看终端。", file=sys.stderr)


def main(args):
    if not args:
        print("Usage: pet pip install PACKAGE | pet python script.py")
        return 2
    args, name, pip = plan(args)
    reporter = Reporter(name)
    reporter.worker.start()
    code, cancelled, child = 1, False, None
    try:
        training = name.lower() in PYTHON and len(args)>1 and args[1].lower().endswith(".py")
        if name in ("ffmpeg", "git clone"):
            # 媒体数据可能走标准输出，只观察标准错误中的进度行。
            child = subprocess.Popen(args, stderr=subprocess.PIPE, text=True, encoding="utf-8", errors="replace")
            with child.stderr:
                for line in child.stderr:
                    print(line, end="", file=sys.stderr, flush=True)
                    reporter.observe(line)
        elif pip or training or name.lower() in ("mvn", "mvn.cmd", "mvnw.cmd", "gradle", "gradlew", "npm install", "npm ci"):
            # 解析脚本和构建工具的标准输出，保留其终端文本。
            child = subprocess.Popen(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                     text=True, encoding="utf-8", errors="replace",
                                     env=dict(os.environ, PYTHONIOENCODING="utf-8", PYTHONUNBUFFERED="1"))
            with child.stdout:
                for line in child.stdout:
                    print(line, end="", flush=True)
                    reporter.observe(line)
        else:
            child = subprocess.Popen(args)
        code = child.wait()
    except KeyboardInterrupt:
        cancelled = True
        code = 130
        if child is not None:
            try:
                child.wait(timeout=2)
            except subprocess.TimeoutExpired:
                child.terminate()
                child.wait()
    except OSError as error:
        print("[pet]", error, file=sys.stderr)
        code = 127
    finally:
        reporter.finish(code, cancelled)
    return code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
