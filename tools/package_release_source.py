#!/usr/bin/env python3
"""Package the clean Git HEAD and pinned build resources, not local secrets."""
from pathlib import Path
import json
import subprocess
import tempfile
import zipfile
import build_native as build
import prepare_azw3 as azw
import prepare_djvu as djvu

ROOT = Path(__file__).resolve().parents[1]


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT)


def main():
    if git('status','--porcelain','--untracked-files=normal').strip():
        raise ValueError('Commit or resolve working-tree changes first; source must correspond to a clean Git HEAD.')
    build.validate_project(ROOT)
    build.reader_assets(ROOT)
    build.verify_bundled_fonts(ROOT)
    assets = {
        'app/src/main/assets/reader_fonts/SourceHanSerifCN-VF.ttf.woff2': build.BUNDLED_FONT_DIGESTS['SourceHanSerifCN-VF.ttf.woff2'],
        'third_party/native-formats/downloads/libmobi-'+azw.COMMIT+'.zip': build.MOBI_DIGEST,
        'third_party/native-formats/downloads/'+djvu.TOP+'.tar.gz': djvu.DIGEST,
    }
    for name, digest in assets.items():
        if azw.sha(ROOT/name) != digest:
            raise ValueError('Build resource SHA-256 mismatch: '+name)
    commit = git('rev-parse','HEAD').decode('ascii').strip()
    output = ROOT/'native-output'; output.mkdir(exist_ok=True)
    dest = output/('shuheng-'+build.VERSION+'-corresponding-source.zip')
    with tempfile.TemporaryDirectory(prefix='source-release-',dir=output) as temp:
        pending = Path(temp)/dest.name
        pending.write_bytes(git('archive','--format=zip','--prefix=Shuheng/',commit))
        with zipfile.ZipFile(pending,'a',compression=zipfile.ZIP_DEFLATED) as z:
            existing = set(z.namelist())
            for name in assets:
                if 'Shuheng/'+name in existing:
                    raise ValueError('Unexpected tracked cache: '+name)
                z.write(ROOT/name,'Shuheng/'+name)
            z.writestr('Shuheng/RELEASE_SOURCE.json',json.dumps({'version':build.VERSION,'commit':commit,'pinned_resources_sha256':assets},indent=2)+'\n')
        with zipfile.ZipFile(pending) as z:
            if z.testzip() is not None:
                raise ValueError('Corrupt source archive')
        pending.replace(dest)
    digest=azw.sha(dest)
    dest.with_name(dest.name+'.sha256').write_text(digest+'  '+dest.name+'\n',encoding='ascii')
    print('Corresponding source candidate:',dest)
    print('Git commit:',commit)
    print('SHA-256:',digest)
    print('Publish only with the APK built from this exact commit and after license review.')


if __name__=='__main__':
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        raise SystemExit(str(exc))
