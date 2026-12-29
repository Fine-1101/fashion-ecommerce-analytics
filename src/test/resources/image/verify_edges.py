"""Real filesystem and database edge checks. Uses the actual vision model for the fabric case."""
from pathlib import Path
import hashlib
import json
from verify_live import ROOT, request, multipart, save


def upload(run, relative, picture, label):
    values = [('sourceRef', label), ('authorizedBy', '自动化课程验收测试'), ('authorized', 'true'), ('relativePaths', relative)]
    body, kind = multipart([(relative, picture)], values)
    return request(f'/runs/{run}/image-batches', 'POST', raw=body, content_type=kind)


def digest(file):
    return hashlib.sha256(file.read_bytes()).hexdigest()


if __name__ == '__main__':
    sample = ROOT / '数据集' / '04-测试评估数据' / '服装图片' / '选图测试' / '面料与配件' / 'S20.jpg'
    original_hash = digest(sample)
    run = request('/runs', 'POST', {})['runId']
    poster = upload(run, 'product/nested/ya(1).jpg', sample, '教学测试场景，使用许可内样本构造子目录已有海报文件，验证按命名整组跳过。')
    prefix = f'/runs/{run}/image-batches/{poster["batchId"]}'
    recognition = request(prefix + '/recognize', 'POST', {})
    assert recognition['newlyRecognized'] == 0
    preview = request(prefix + '/preview', 'POST', {})
    posters = [mapping for mapping in preview['mappings'] if mapping['category'] == 'ya']
    assert len(posters) == 3 and all(mapping['state'] == 'SKIPPED' for mapping in posters)
    save('live-poster-skip.json', {'runId': run, 'recognition': recognition, 'preview': preview})

    fabric = upload(run, 'product/nested/fabric.jpg', sample, '课程 S20 面料样本，来源及许可见七类选图说明，验证缺图、已有目标冲突和重复执行。')
    prefix = f'/runs/{run}/image-batches/{fabric["batchId"]}'
    recognition = request(prefix + '/recognize', 'POST', {})
    assert recognition['failed'] == 0 and recognition['newlyRecognized'] == 1
    output = Path(fabric['outputDir'])
    output.mkdir(parents=True, exist_ok=True)
    target = output / 'yk.jpg'
    target.write_bytes(b'PREEXISTING-TEST-TARGET-DO-NOT-OVERWRITE')
    preexisting = digest(target)
    preview = request(prefix + '/preview', 'POST', {})
    mapping = next(mapping for mapping in preview['mappings'] if mapping['category'] == 'yk')
    assert mapping['state'] == 'CONFLICT'
    first = request(prefix + '/execute', 'POST', {'previewToken': preview['previewToken'], 'confirmed': True})
    assert first['copied'] == 0 and first['conflicts'] == 1 and digest(target) == preexisting
    assert first['batch']['counts']['MISSING'] > 0
    save('live-conflict-and-missing.json', {'recognition': recognition, 'preview': preview, 'execution': first,
                                         'existingTargetUnchanged': digest(target) == preexisting})
    target.unlink()  # This is the test-owned target created above, inside its dedicated output directory.
    next_preview = request(prefix + '/preview', 'POST', {})
    copied = request(prefix + '/execute', 'POST', {'previewToken': next_preview['previewToken'], 'confirmed': True})
    assert copied['copied'] == 1 and not copied['failures']
    before = {'hash': digest(target), 'mtimeNs': target.stat().st_mtime_ns}
    repeated = request(prefix + '/execute', 'POST', {'previewToken': next_preview['previewToken'], 'confirmed': True})
    assert repeated['copied'] == 0 and repeated['alreadyCompleted'] == 1 and not repeated['failures']
    assert digest(target) == before['hash'] and target.stat().st_mtime_ns == before['mtimeNs']
    assert digest(sample) == original_hash
    save('live-conflict-resolved-and-repeat.json', {'first': copied, 'repeat': repeated, 'originalUnchanged': True,
                                                'outputHashAndModificationTimeUnchanged': True})
    print(json.dumps({'posterGroupSkipped': True, 'missingReported': True, 'existingTargetPreserved': True,
                      'conflictResolved': True, 'repeatedCopied': repeated['copied'], 'sourceUnchanged': True}))
