"""从当前插件源文件生成可重复构建的 Whim 安装包。"""
import json
import pathlib
import zipfile

root = pathlib.Path(__file__).resolve().parent
manifest = json.loads((root / "whim-plugin.json").read_text(encoding="utf-8"))
archive = root.parent / ("app-package-" + manifest["version"] + ".zip")
with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED) as package:
    for name in ("whim-plugin.json", "runtime/program.json", manifest["frontendEntry"]):
        entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
        entry.compress_type = zipfile.ZIP_DEFLATED
        entry.create_system = 3
        entry.external_attr = 0o100644 << 16
        package.writestr(entry, (root / name).read_bytes().replace(b"\r\n", b"\n"))
print(archive)
