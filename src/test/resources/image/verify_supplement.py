"""Real-image checks with explicitly attributed AI-assisted visual reviews.

No reference labels are supplied to AiService. Reviews are submitted only after
the actual provider response and remain separately recorded by the image module.
"""
import hashlib
import json
from pathlib import Path
import time
import urllib.error
import urllib.request
from verify_live import ROOT, BASE, EVIDENCE, multipart, request, save

PICTURES = ROOT / '数据集' / '04-测试评估数据' / '服装图片' / '选图测试'
FILES = {p.stem: p for p in PICTURES.rglob('*') if p.suffix.lower() in {'.jpg', '.png'}}
REVIEWER = 'Codex（AI辅助逐图复核，课程测试）'
# Entered after viewing the supplied contact sheet and the detailed originals.
# Direction is changed only for unambiguous frontal/back/profile views.
OBSERVED = {
    'S01': ('UPPER', 'FRONT', [], '正面人物上半身，头至髋部附近，脚部未入镜'),
    'S02': ('UPPER', 'BACK', [], '人物背面上半身，未见完整头脚同框'),
    'S03': ('UPPER', 'FRONT', [], '正面上衣穿着展示，取景为颈部至髋部'),
    'S04': ('UPPER', 'BACK', [], '上衣背面穿着展示，未包含完整人物'),
    'S05': ('DETAIL', None, [], '胸前口袋、领口与袖口局部特写'),
    'S06': ('DETAIL', None, [], '袖口与肩部局部特写'),
    'S07': ('UPPER', 'FRONT', [], '红色上衣正面穿着展示，头脚未同时出现'),
    'S08': ('DETAIL', None, [], '红色上衣肩部与后侧局部'),
    'S09': ('UPPER', None, ['墨镜', '耳饰'], '人物前倾上半身，墨镜可见，未见全身'),
    'S10': ('UPPER', 'FRONT', ['墨镜'], '人物正面上半身，墨镜可见'),
    'S11': ('UPPER', 'SIDE', [], '人物侧面黑色上衣展示，腿脚未完整入镜'),
    'S12': ('DETAIL', 'FRONT', [], '红色上衣领口、胸部和口袋局部特写'),
    'S13': ('DETAIL', None, [], '红色上衣袖口与侧后肩局部特写'),
    'S14': ('FULL', None, ['腰带', '手表'], '人物头部至双脚可见，自行车属于场景物体'),
    'S15': ('FULL', None, ['眼镜', '腰带'], '人物头脚均可见，连体裤穿搭展示'),
    'S16': ('LOWER', 'FRONT', ['手表'], '主要为腰部以下裤装、腿和鞋，未包含头部'),
    'S17': ('FULL', 'FRONT', [], '无人物，白底完整上衣平铺式展示'),
    'S18': ('FULL', 'FRONT', [], '无人物，完整上衣正面效果图，非实拍来源'),
    'S19': ('FULL', 'BACK', [], '无人物，完整上衣背面效果图，非实拍来源'),
    'S20': ('DETAIL', 'UNKNOWN', [], '无人物，牛仔面料纹理特写'),
    'S21': ('UPPER', 'FRONT', ['围巾', '戒指'], '人物上半身，两手持红色围巾，戒指可见，指甲油不作为服饰配件'),
    'S22': ('DETAIL', None, ['手袋'], '人物局部与手持手袋，衣服金属环不单独计作饰品'),
    'S23': ('UPPER', None, ['帽子', '墨镜', '项链', '手链'], '人物上半身，帽子、眼镜与饰品可见，纹身不作为配件'),
    'S24': ('FULL', None, ['墨镜'], '人物头脚完整出现，手持墨镜'),
}


def prefix(batch):
    return f'/runs/{batch["runId"]}/image-batches/{batch["batchId"]}'


def imported(run, ids, label):
    files = [(f'{i+1:02d}_{key}{FILES[key].suffix}', FILES[key]) for i, key in enumerate(ids)]
    values = [('sourceRef', label + '。素材来源许可沿用课程七类选图说明，场景及复核明确为教学测试。'),
              ('authorizedBy', 'Codex（用户授权的课程测试执行）'), ('authorized', 'true')]
    values.extend(('relativePaths', name) for name, _ in files)
    raw, kind = multipart(files, values)
    batch = request(f'/runs/{run}/image-batches', 'POST', raw=raw, content_type=kind)
    save(f'supplement-batch-{batch["batchId"]}-import.json', batch)
    started = time.monotonic()
    result = request(prefix(batch) + '/recognize', 'POST', {})
    save(f'supplement-batch-{batch["batchId"]}-raw-recognition.json', {'elapsedSeconds': round(time.monotonic()-started, 3), **result})
    assert result['failed'] == 0 and result['newlyRecognized'] == len(ids), result
    return result['batch']


def reviewed(batch):
    rows = []
    changed = 0
    for image in list(batch['images']):
        key = Path(image['relativePath']).stem.split('_', 1)[1]
        shot, direction, accessories, rationale = OBSERVED[key]
        old = image['features']
        values = {name: old[name] for name in ['hasPerson', 'direction', 'shotType', 'isFlatLay', 'isFabricDetail', 'accessories']}
        values.update({'hasPerson': key not in {'S17','S18','S19','S20'}, 'shotType': shot,
                       'isFlatLay': key in {'S17','S18','S19'}, 'isFabricDetail': key == 'S20', 'accessories': accessories})
        if direction:
            values['direction'] = direction
        different = [name for name in values if values[name] != old[name]]
        if different:
            batch = request(prefix(batch) + f'/images/{image["imageId"]}/review', 'PUT',
                            {'values': values, 'reviewedBy': REVIEWER,
                             'reason': '依据原始图片逐图复核。' + rationale + '。本条为 AI 辅助测试复核，不代表真实业务批准。'})
            changed += 1
        rows.append({'file': key, 'imageId': image['imageId'], 'callId': old['callId'],
                     'reviewedBy': REVIEWER, 'basis': rationale, 'changedFields': different,
                     'before': {name: old[name] for name in values}, 'after': values})
    return batch, rows, changed


def preview(batch):
    return request(prefix(batch) + '/preview', 'POST', {})


def mapping(batch, name):
    return next(row for row in batch['mappings'] if Path(row['targetName']).stem == name)


def output_twice(batch):
    body = {'previewToken': batch['previewToken'], 'confirmed': True}
    first = request(prefix(batch) + '/execute', 'POST', body)
    assert not first['failures']
    before = {}
    for row in first['batch']['mappings']:
        if row['state'] != 'COMPLETED':
            continue
        file = Path(batch['outputDir']) / row['targetName']
        image = next(i for i in batch['images'] if i['imageId'] == row['imageId'])
        digest = hashlib.sha256(file.read_bytes()).hexdigest()
        assert digest == image['features']['sha256']
        before[row['targetName']] = (digest, file.stat().st_mtime_ns)
    second = request(prefix(batch) + '/execute', 'POST', body)
    assert second['copied'] == 0 and second['alreadyCompleted'] == len(before) and not second['failures']
    for name, state in before.items():
        file = Path(batch['outputDir']) / name
        assert state == (hashlib.sha256(file.read_bytes()).hexdigest(), file.stat().st_mtime_ns)
    return {'first': first, 'repeat': second, 'preservedFiles': len(before)}


def test_color_confirmation(batch):
    old_preview = preview(batch)
    batch = request(prefix(batch) + '/clarifications/COLOR_MEANING', 'PUT',
                    {'answer': '教学测试规则，优先侧面，仅用于验证排除主图与缺图机制，不作为“下面”的正式业务解释。',
                     'confirmedBy': 'Codex（测试角色，非业务代表批准）', 'directions': ['SIDE'], 'shotTypes': []})
    try:
        request(prefix(batch) + '/execute', 'POST', {'previewToken': old_preview['previewToken'], 'confirmed': True})
        raise AssertionError('Old preview incorrectly accepted')
    except urllib.error.HTTPError as failure:
        assert failure.code == 409
    return preview(batch)


if __name__ == '__main__':
    run = request('/runs', 'POST', {})['runId']
    save('supplement-context.json', {'runId': run, 'startedAt': time.strftime('%Y-%m-%d %H:%M:%S')})
    original_hashes = {key: hashlib.sha256(path.read_bytes()).hexdigest() for key, path in FILES.items()}
    print(json.dumps({'step': 'begin', 'runId': run}), flush=True)

    full = imported(run, sorted(OBSERVED), 'D 模块补充验收，24 张真实图片逐图复核与完整七类规则检查')
    full, audit, changes = reviewed(full)
    save('supplement-visual-audit.json', {'reviewedCount': len(audit), 'correctedImages': changes,
         'note': '这是本次逐图复核记录，不是独立人工真值或模型准确率统计。效果图沿用课程参考中平铺式展示口径，来源单列。', 'images': audit})
    full = preview(full)
    assert len(full['mappings']) == 20
    assert full['counts']['MISSING'] == 1 and mapping(full, 'yc')['state'] == 'MISSING'
    assert all(mapping(full, f'ya({i})')['state'] == 'PREVIEW' for i in (1,2,3))
    main = {mapping(full, f'yz({i})')['imageId'] for i in range(1,6)}
    posters = {mapping(full, f'ya({i})')['imageId'] for i in (1,2,3)}
    assert len(main) == 5
    assert not posters.intersection(row['imageId'] for row in full['mappings'] if row['category'] == 'yo')
    selected_accessories = {Path(mapping(full, f'o({i})')['relativePath']).stem.split('_',1)[1] for i in (1,2,3)}
    assert selected_accessories == {'S21','S22','S23'}, selected_accessories
    save('supplement-full-preview.json', full)
    save('supplement-full-execution.json', output_twice(full))
    # First prove the unconfirmed slot stays pending, then exercise it under a clearly marked test rule.
    full_test = test_color_confirmation(full)
    assert full_test['counts']['COMPLETED'] == 19 and full_test['counts']['PREVIEW'] == 1
    all_seven = output_twice(full_test)
    assert all_seven['repeat']['batch']['counts']['COMPLETED'] == 20
    save('supplement-all-seven-test-rule.json', {'note': '颜色图解释仅为教学测试配置，正式业务解释仍待确认。',
          'preview': full_test, 'execution': all_seven})
    print(json.dumps({'step': 'full-reviewed', 'batchId': full['batchId'], 'reviewed': len(audit), 'correctedImages': changes,
                      'expectedColorPending': True, 'output': 19}), flush=True)

    paired_ids = ['S01','S11','S02','S14','S17','S09']
    paired = imported(run, paired_ids, '颜色图真实图片 A/B 测试，A 已作主图，B 为唯一剩余人物候选')
    paired, _, _ = reviewed(paired)
    paired = test_color_confirmation(paired)
    color = mapping(paired, 'yc')
    assert color['state'] == 'PREVIEW' and color['relativePath'].startswith('06_S09')
    assert color['imageId'] not in {mapping(paired, f'yz({i})')['imageId'] for i in range(1,6)}
    save('supplement-color-with-b.json', {'preview': paired, 'execution': output_twice(paired), 'oldPreviewRejected': True})
    print(json.dumps({'step': 'color-with-b-passed', 'batchId': paired['batchId']}), flush=True)

    removed = imported(run, paired_ids[:-1], '移除唯一颜色图候选 B 后重新导入，验证真实图片缺图')
    removed, _, _ = reviewed(removed)
    removed = test_color_confirmation(removed)
    assert mapping(removed, 'yc')['state'] == 'MISSING' and mapping(removed, 'yc')['imageId'] is None
    save('supplement-color-without-b.json', {'preview': removed, 'execution': output_twice(removed)})
    print(json.dumps({'step': 'color-without-b-passed', 'batchId': removed['batchId']}), flush=True)

    no_back = imported(run, ['S01','S11','S14','S09','S17'], '缺少背面照片，使用另一张不同模特照替代')
    no_back, _, _ = reviewed(no_back)
    no_back = preview(no_back)
    back = mapping(no_back, 'yz(3)')
    assert back['state'] == 'PREVIEW' and '替代' in back['reason']
    assert len({mapping(no_back, f'yz({i})')['imageId'] for i in range(1,5)}) == 4
    save('supplement-missing-back.json', {'preview': no_back, 'execution': output_twice(no_back)})
    print(json.dumps({'step': 'missing-back-passed', 'batchId': no_back['batchId']}), flush=True)

    assert all(hashlib.sha256(FILES[key].read_bytes()).hexdigest() == value for key, value in original_hashes.items())
    summary = {'runId': run, 'fullBatchId': full['batchId'], 'colorWithB': paired['batchId'], 'colorWithoutB': removed['batchId'],
               'missingBack': no_back['batchId'], 'reviewedImages': len(audit), 'correctedImages': changes,
               'realCloudImageCalls': 40, 'fullBatchCopiedBeforeColorConfirmation': 19,
               'fullBatchCompletedUnderTestColorRule': 20, 'originalFilesUnchanged': True,
               'formalColorMeaning': 'PENDING', 'allScenarioAssertionsPassed': True,
               'completedAt': time.strftime('%Y-%m-%d %H:%M:%S')}
    save('supplement-summary.json', summary)
    with urllib.request.urlopen(BASE+f'/runs/{run}/calls/export', timeout=30) as response:
        logs = response.read()
    assert b'sk-ws-' not in logs and b';base64,' not in logs
    (EVIDENCE / f'supplement-run-{run}-model-calls.jsonl').write_bytes(logs)
    print(json.dumps(summary), flush=True)
