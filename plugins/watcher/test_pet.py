"""离线集成检查：临时 wheel、真实 pip、临时 HTTP 接收端。"""
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path

import subprocess
import shutil
import sys
import tempfile
import threading
from unittest.mock import patch
import zipfile
import pet


def check():
    events = []

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            assert self.path == "/watch/command"
            assert self.headers["Authorization"] == "Bearer test"
            events.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
            self.send_response(204)
            self.end_headers()

        def log_message(self, *args):
            pass

    with tempfile.TemporaryDirectory() as tmp, HTTPServer(("127.0.0.1", 0), Handler) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        root = Path(tmp)
        key = root / "key"
        key.write_text("test")
        wheel = root / "pet_demo-1.0-py3-none-any.whl"
        info = "pet_demo-1.0.dist-info/"
        with zipfile.ZipFile(wheel, "w") as z:
            z.writestr("pet_demo.py", "VALUE = 42\n")
            z.writestr(info+"METADATA", "Metadata-Version: 2.1\nName: pet-demo\nVersion: 1.0\n")
            z.writestr(info+"WHEEL", "Wheel-Version: 1.0\nRoot-Is-Purelib: true\nTag: py3-none-any\n")
            z.writestr(info+"RECORD", "")
        with patch.object(pet, "KEY", key), patch.object(pet, "PORT", server.server_port):
            flags = ["--disable-pip-version-check", "--no-index", "--no-deps", "--no-cache-dir",
                     "--find-links", tmp, "--target", str(root / "site")]
            assert pet.main(["pip", "install", "pet-demo", *flags]) == 0
            assert (root / "site/pet_demo.py").exists()
            assert events[-1]["phase"] == "SUCCESS"
            assert any(e["phase"] == "INSTALLING" for e in events)
            assert pet.main(["pip", "install", "no-such-pet-wheel", *flags]) == 1
            assert events[-1]["phase"] == "FAILED"
            assert pet.main([sys.executable, "-c", "raise SystemExit(7)"]) == 7
            assert events[-1]["code"] == 7
            assert tmp not in str(events) and "SystemExit" not in str(events)
            print("Frames:", [event["phase"] for event in events])
            with patch.object(pet, "KEY", root / "missing"):
                assert pet.main([sys.executable, "-c", "pass"]) == 0
        # 临时项目与随机端口，避免修改现有配对或向实际桌宠发送测试消息。
        for shell in ("powershell.exe", "pwsh"):
            if not shutil.which(shell):
                continue
            module = root / "plugins/watcher"
            module.mkdir(parents=True, exist_ok=True)
            shutil.copy(Path(pet.__file__).with_name("PetWatch.psm1"), module)
            shutil.copytree(Path(pet.__file__).with_name("terminal"), module / "terminal", dirs_exist_ok=True)
            data = root / ".polypet-dev/data/watcher"
            data.mkdir(parents=True, exist_ok=True)
            shutil.copy(key, data / "pair.key")
            (module / "pet.py").write_text(Path(pet.__file__).read_text(encoding="utf8")
                    .replace("PORT = 47831", f"PORT = {server.server_port}"), encoding="utf8")
            (root / "with spaces.py").write_text("import sys\nassert sys.argv[1:]==['two words', '--test']\nprint('Epoch 1/8')\nsys.exit(17)\n")
            script = root / "test.ps1"
            script.write_text(r"""
$ErrorActionPreference = 'Stop'
function git { 'custom' }
Import-Module .\plugins\watcher\PetWatch.psm1
if ((git) -ne 'custom') { throw 'shadowed function' }
if ((Get-Command python).Source -ne 'PetWatch') { throw 'wrapper missing' }
if (('abc' | python -c 'print(input())') -ne 'abc') { throw 'pipeline failed' }
python '.\with spaces.py' 'two words' --test
if ($? -or $LASTEXITCODE -ne 17) { throw 'exit status lost' }
Remove-Module PetWatch
if ((Get-Command python).CommandType -ne 'Application') { throw 'unload failed' }
""")
            events.clear()
            subprocess.run([shell, "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", str(script)],
                           check=True, cwd=root, timeout=30)
            assert events[-1]["code"] == 17 and events[-1]["metric"] == "1/8", events
            assert "two words" not in str(events) and len({e["id"] for e in events}) == 1
        server.shutdown()
        for prefix, phase in pet.PHASES.items():
            reporter = pet.Reporter("pip install")
            reporter.observe("  " + prefix + "package")
            assert reporter.phase == phase
        training = pet.Reporter("python")
        training.observe("Epoch 2/10 loss: 0.52")
        assert training.metric == "2/10 loss 0.52"
        training.observe("\x1b[32mEpoch [3 / 10]\x1b[0m loss=4.3e-5")
        assert training.metric == "3/10 loss 0.000043"
        training.observe("epoch: 4/10 Loss: .75")
        assert training.metric == "4/10 loss 0.75"
        training.observe("epoch: 11/10 Loss: 1")
        assert training.metric == "4/10 loss 0.75"
        for invalid in ["NaN", "Inf", "2.7e-", "1.3e-999999", "2.1e+99", "-0.4", "3.4.5", "0xFF"]:
            training.observe("Epoch 5/10 loss: " + invalid)
            assert training.metric == "5/10", invalid
        assert pet.loss_value("loss: 0.0000e-7") == "0"
        assert pet.loss_value("loss=1.2E+3") == "1200"
        launcher = pet.Reporter("py")
        launcher.observe("Epoch 3/12 loss=0.284")
        assert launcher.metric == "3/12 loss 0.284"
        maven = pet.Reporter("mvn")
        maven.observe("[INFO] Building polypet 0.1 [3/12]")
        assert maven.metric == "3/12"
        assert maven.id != training.id
        for cmd, line, phase, metric in [
            (["git.exe", "clone", "private"], "Receiving objects: 12% (3/25)", "RECEIVING", "3/25"),
            (["git", "clone"], "Resolving deltas: 2% (1/50)", "RESOLVING", "1/50"),
            (["npm.cmd", "ci"], "added 4 packages", "INSTALLING", None),
            (["gradle.bat", "build"], "> Task :compile", "BUILDING", None),
            (["pip.exe", "install", "-r"], "Collecting test", "COLLECTING", None),
            (["ffmpeg", "-i", "private"], "time=00:01:03.21", "ENCODING", "63/120")]:
            reporter = pet.Reporter(pet.plan(cmd)[1])
            reporter.observe("Duration: 00:02:00.20")
            reporter.observe(line)
            assert (reporter.phase, reporter.metric) == (phase, metric), cmd
        print("Offline pip and exit code checks passed")


if __name__ == "__main__":
    check()
