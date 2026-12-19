#!/usr/bin/env python3
"""Arma dist/ con los unicos archivos que se publican. Lo que no esta en PUBLIC no sale a internet."""
import re
import shutil
import sys
from pathlib import Path

import profesiones

ROOT = Path(__file__).resolve().parent.parent
DIST = ROOT / "dist"
PUBLIC = [
    "landing.html", "cuenta.html", "profesor.html", "alumno.html", "backoffice.html", "admin.html", "pago.html",
    "privacy.html", "swagger.html",
    "ui.css", "mc.css", "app.css", "landing.css",
    "app.js", "profesor.js", "admin.js", "chatbot.js", "micuota-config.js", "session-telemetry.js", "origen.js",
    "favicon.svg", "og-cover.svg", "robots.txt", "sitemap.xml", "humans.txt", "ads.txt", "llms.txt",
    "assets", "vendor", ".well-known",
]
LOCAL_REFERENCE = re.compile(r'(?:src|href)="/?([^"#?:${}]+\.(?:html|css|js|svg|png|xml|txt))(?:[?#][^"]*)?"')


def main() -> int:
    shutil.rmtree(DIST, ignore_errors=True)
    DIST.mkdir()
    for name in PUBLIC:
        source = ROOT / name
        if source.is_dir():
            shutil.copytree(source, DIST / name, ignore=shutil.ignore_patterns(".DS_Store"))
        else:
            shutil.copy2(source, DIST / name)  # si falta un archivo, el build falla

    for page in profesiones.PAGES:
        (DIST / f"{page['slug']}.html").write_text(profesiones.render(page), encoding="utf-8")

    broken = sorted(
        f"{page.name} -> {reference}"
        for page in DIST.glob("*.html")
        for reference in LOCAL_REFERENCE.findall(page.read_text(encoding="utf-8"))
        if not (DIST / reference).exists()
    )
    if broken:
        print("Referencias a archivos que no se publican:", *broken, sep="\n  ", file=sys.stderr)
        return 1
    print(f"dist/ listo: {sum(1 for path in DIST.rglob('*') if path.is_file())} archivos")
    return 0


if __name__ == "__main__":
    sys.exit(main())
