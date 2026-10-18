"""Fetch the pinned Gradle distribution; no machine-wide changes."""
import hashlib
import os
import urllib.request
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parents[1]
cache = root / 'tools' / '.cache'
cache.mkdir(parents=True, exist_ok=True)
version = '8.11.1'
archive = cache / f'gradle-{version}-bin.zip'
if not archive.exists():
    print('Downloading Gradle', flush=True)
    urllib.request.urlretrieve(f'https://downloads.gradle.org/distributions/gradle-{version}-bin.zip', archive)
expected = urllib.request.urlopen(f'https://downloads.gradle.org/distributions/gradle-{version}-bin.zip.sha256').read().decode().strip()
assert hashlib.sha256(archive.read_bytes()).hexdigest() == expected, 'Gradle checksum mismatch'
if not (cache / f'gradle-{version}' / 'bin' / 'gradle.bat').exists():
    with zipfile.ZipFile(archive) as z:
        z.extractall(cache)
print('Gradle ready', flush=True)
