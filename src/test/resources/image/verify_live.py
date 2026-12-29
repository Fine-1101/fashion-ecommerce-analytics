"""Run the real image pipeline against the dedicated local backend and dataset."""
from pathlib import Path
import json
import mimetypes
import os
import time
import urllib.request
import uuid

ROOT = Path(os.environ.get('IMAGE_WORKSPACE', str(Path.cwd().parent))).resolve()
BASE = os.environ.get('IMAGE_API_BASE', 'http://127.0.0.1:8086/api')
EVIDENCE = ROOT / 'delivery' / 'evidence'
EVIDENCE.mkdir(parents=True, exist_ok=True)


def request(path, method='GET', value=None, raw=None, content_type=None):
    data = raw if raw is not None else json.dumps(value, ensure_ascii=False).encode('utf-8') if value is not None else None
    headers = {'Content-Type': content_type or 'application/json; charset=utf-8'}
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=1200) as response:
        body = json.load(response)
        return body['data']


def save(name, value):
    (EVIDENCE / name).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')


def multipart(files, values):
    boundary = 'ImageBoundary' + uuid.uuid4().hex
    body = bytearray()
    for name, value in values:
        body.extend(f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'.encode('utf-8'))
    for relative, file in files:
        body.extend(f'--{boundary}\r\nContent-Disposition: form-data; name="files"; filename="{file.name}"\r\nContent-Type: {mimetypes.guess_type(file)[0]}\r\n\r\n'.encode('utf-8'))
        body.extend(file.read_bytes())
        body.extend(b'\r\n')
    body.extend(f'--{boundary}--\r\n'.encode())
    return bytes(body), 'multipart/form-data; boundary=' + boundary


if __name__ == '__main__':
    sample = ROOT / '数据集' / '04-测试评估数据' / '服装图片' / '选图测试'
    files = sorted((str(file.relative_to(sample)).replace('\\', '/'), file) for file in sample.rglob('*') if file.suffix.lower() in {'.jpg', '.jpeg', '.png', '.webp'})
    run = request('/runs', 'POST', {})['runId']
    values = [('sourceRef', '课程数据集七类选图测试，来源及许可见七类选图说明.md。跨款规则验证，不证明同一 SKU。'),
              ('authorizedBy', '自动化测试执行（课程验证）'), ('authorized', 'true')]
    values.extend(('relativePaths', relative) for relative, _ in files)
    body, content_type = multipart(files, values)
    batch = request(f'/runs/{run}/image-batches', 'POST', raw=body, content_type=content_type)
    context = {'runId': run, 'batchId': batch['batchId'], 'fileCount': len(files), 'sourceDirectory': str(sample),
               'url': f'http://127.0.0.1:5176/images?runId={run}&batchId={batch["batchId"]}'}
    save('live-context.json', context)
    save('live-import.json', batch)
    print(json.dumps({'step': 'imported', **context}, ensure_ascii=False), flush=True)
    start = time.monotonic()
    result = request(f'/runs/{run}/image-batches/{batch["batchId"]}/recognize', 'POST', {})
    save('live-recognition.json', {'elapsedSeconds': round(time.monotonic() - start, 3), **result})
    print(json.dumps({'step': 'recognized', 'success': result['newlyRecognized'], 'failed': result['failed'], 'reused': result['reused']}), flush=True)
    preview = request(f'/runs/{run}/image-batches/{batch["batchId"]}/preview', 'POST', {})
    save('live-preview.json', preview)
    print(json.dumps({'step': 'preview', 'counts': preview['counts'], 'categories': preview['categories']}, ensure_ascii=False), flush=True)
    if result['newlyRecognized'] != len(files) or result['failed']:
        raise SystemExit('Some real vision requests failed. Inspect the saved results and model call logs.')
