#!/usr/bin/env python3
"""Extract a defined DEX class/method, avoiding apkanalyzer's multidex first-reference ambiguity."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import tempfile
import zipfile

PINNED_SHA256 = '4b8122b77b2ab5ce2476764f28b5778fd452ddd28a4331ce646e7649ce35aa06'


def uleb(data, offset):
    value = shift = 0
    while True:
        byte = data[offset]
        offset += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, offset
        shift += 7
        if shift >= 35:
            raise ValueError('Invalid DEX uleb128')


def definitions(data):
    if data[:4] != b'dex\n':
        raise ValueError('Expected DEX file')
    sn, so, tn, to = struct.unpack_from('<4I', data, 56)
    cn, co = struct.unpack_from('<2I', data, 96)
    strings = []
    for index in range(sn):
        offset = struct.unpack_from('<I', data, so + index * 4)[0]
        _, offset = uleb(data, offset)
        strings.append(data[offset:data.index(b'\0', offset)].decode('utf-8', 'replace'))
    types = [strings[struct.unpack_from('<I', data, to + index * 4)[0]] for index in range(tn)]
    return {types[struct.unpack_from('<I', data, co + index * 32)[0]] for index in range(cn)}


def self_test():
    assert uleb(bytes([0xe5, 0x8e, 0x26]), 0) == (624485, 3)
    data = bytearray(192)
    data[:8] = b'dex\n035\0'
    struct.pack_into('<4I', data, 56, 2, 112, 2, 120)
    struct.pack_into('<2I', data, 96, 1, 128)
    struct.pack_into('<2I', data, 112, 160, 174)
    struct.pack_into('<2I', data, 120, 0, 1)
    struct.pack_into('<I', data, 128, 1)
    data[160:174] = b'\x0cLReferenced;\0'
    data[174:185] = b'\x09LDefined;\0'
    assert definitions(data) == {'LDefined;'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path)
    parser.add_argument('--class', dest='class_name')
    parser.add_argument('--method')
    parser.add_argument('--output', type=Path)
    parser.add_argument('--apkanalyzer', default='/home/neo/Android/Sdk/cmdline-tools/latest/bin/apkanalyzer')
    parser.add_argument('--self-test', action='store_true')
    args = parser.parse_args()
    self_test()
    if args.self_test:
        print('uleb128 and class-definition-vs-reference checks passed')
        return
    if not args.apk or not args.class_name or not args.output:
        parser.error('--apk, --class and --output are required')
    apk_hash = hashlib.sha256(args.apk.read_bytes()).hexdigest()
    if apk_hash != PINNED_SHA256:
        raise ValueError('APK differs from the pinned 6.7.9 artifact')
    descriptor = 'L' + args.class_name.replace('.', '/') + ';'
    matches = []
    with zipfile.ZipFile(args.apk) as apk:
        for name in apk.namelist():
            if name.endswith('.dex'):
                data = apk.read(name)
                if descriptor in definitions(data):
                    matches.append((name, data))
    if len(matches) != 1:
        raise ValueError(f'Expected exactly one defining DEX, found {[name for name, _ in matches]}')
    dex_name, data = matches[0]
    with tempfile.TemporaryDirectory(prefix='tasker-native-dex-', dir='/dev/shm') as temp:
        dex = Path(temp) / dex_name
        dex.write_bytes(data)
        command = [args.apkanalyzer, 'dex', 'code', '--class', args.class_name]
        if args.method:
            command += ['--method', args.method]
        result = subprocess.run(command + [str(dex)], capture_output=True, check=True)
    if not result.stdout.strip() or b'.method' not in result.stdout:
        raise ValueError('Empty or non-method extraction; no artifact written')
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(result.stdout)
    provenance = {'apkSha256': apk_hash, 'definingDex': dex_name, 'dexSha256': hashlib.sha256(data).hexdigest(), 'class': args.class_name, 'method': args.method, 'output': args.output.name, 'sha256': hashlib.sha256(result.stdout).hexdigest(), 'command': command + ['<isolated defining DEX>']}
    args.output.with_suffix(args.output.suffix + '.provenance.json').write_text(json.dumps(provenance, indent=2) + '\n')
    print(json.dumps({key: provenance[key] for key in ['definingDex', 'class', 'method', 'output', 'sha256']}))


if __name__ == '__main__':
    main()
