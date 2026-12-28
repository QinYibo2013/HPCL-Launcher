#!/usr/bin/env python3
"""Check upstream without executing upstream build scripts or changing the checked-out branch."""
import argparse
import datetime
import json
import os
from pathlib import Path
import re
import subprocess
import urllib.request

LOCK = Path('config/hmcl-core.json')
SOURCE = 'https://github.com/HMCL-dev/HMCL'
ROOTS = ('HMCLCore/src/main/java/', 'HMCLCore/src/test/java/', 'HMCLBoot/src/main/java/', 'HMCLBoot/src/test/java/')
SAFE = re.compile(r'^[a-zA-Z0-9_./-]+\.java$')

def git(*args, **kw):
    return subprocess.check_output(['git', *args], **kw).decode().strip()

def short(ref):
    return ref[:12]

def write_report(lines):
    report = '\n'.join(lines) + '\n'
    Path('hmcl-report.md').write_text(report, encoding='utf-8')
    print(report[:3000])
    if os.getenv('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as out:
            out.write(report[:100000])

def classify(path, custom):
    if '/ui/' in path or '/theme/' in path or '/javafx/' in path:
        return '界面，仅评估业务逻辑'
    if '/upgrade/' in path or path.endswith(('.png','.ico','.svg')) or '/branding/' in path:
        return '排除品牌、图标和更新渠道'
    if any(path.startswith(c) for c in custom):
        return '保留 HPCL 改动，人工适配'
    if path.endswith(('.toml','.gradle.kts','.gradle')):
        return '依赖，人工兼容性测试'
    if path.startswith(ROOTS) and SAFE.fullmatch(path) and '..' not in path:
        return '内核候选'
    return '业务或资源，人工适配'

def output(**kwargs):
    if os.environ.get('GITHUB_OUTPUT'):
        with open(os.environ['GITHUB_OUTPUT'],'a') as f:
            for key,value in kwargs.items():
                print(f'{key}={value}',file=f)

def main():
    args=argparse.ArgumentParser()
    args.add_argument('--prepare', action='store_true')
    args.add_argument('--tag')
    args.add_argument('--commit', help='Inspect a specific stable ancestor as the end of the range')
    args.add_argument('--date',default=datetime.datetime.now(datetime.timezone.utc).date().isoformat())
    opt=args.parse_args()
    date=datetime.date.fromisoformat(opt.date).isoformat()
    lock=json.loads(LOCK.read_text(encoding='utf-8'))
    if opt.tag:
        tag=opt.tag
    else:
        req=urllib.request.Request('https://api.github.com/repos/HMCL-dev/HMCL/releases/latest', headers={'User-Agent':'HPCL-sync'})
        token=os.environ.get('HMCL_READ_TOKEN')
        if token:
            req.add_unredirected_header('Authorization', 'Bearer '+token)
        with urllib.request.urlopen(req,timeout=30) as response:
            release=json.load(response)
        if release['draft'] or release['prerelease']: raise ValueError('Expected a stable release')
        tag=release['tag_name']
    if not re.fullmatch(r'v[0-9]+(?:\.[0-9]+){2}',tag): raise ValueError('Unexpected stable tag')
    git('fetch','--quiet','--no-tags',SOURCE+'.git','+refs/tags/'+tag+':refs/hmcl/stable','+refs/heads/main:refs/hmcl/dev')
    stable=git('rev-parse','refs/hmcl/stable^{commit}')
    dev=git('rev-parse','refs/hmcl/dev')
    base=lock['baselineSha']
    if lock.get('lastSuccessfulSync') != base:
        raise ValueError('Kernel baseline does not match successful integration')
    # Only a human-reviewed merge can advance the comparison point.
    if lock.get('candidate'):
        candidate=lock['candidate']['source']
        if not re.fullmatch('[a-f0-9]{40}', candidate):
            raise ValueError('Invalid previous candidate SHA')
        git('merge-base','--is-ancestor',base,candidate)
        base=candidate
    target=opt.commit or stable
    if not all(re.fullmatch('[a-f0-9]{40}',x) for x in (base,target)): raise ValueError('Full SHA required')
    git('merge-base','--is-ancestor',target,stable)
    git('fetch','--quiet','--no-tags',SOURCE+'.git',base)
    if target!=base and subprocess.call(['git','merge-base','--is-ancestor',base,target])!=0:
        write_report(['# HMCL 版本分叉', '提交区间不连续，禁止自动移植。请人工检查。',base,target])
        output(changed='false')
        return
    lines=['# HMCL 上游检查', '',f'稳定版 [{tag}]({SOURCE}/releases/tag/{tag}) · {stable}',
           f'开发分支 {dev} · 与稳定版相比新增 {git("rev-list","--count",stable+".."+dev)} 个提交',
           f'审查区间 {base} → {target}，HPCL 内核基线 {lock["version"]}', '']
    for end,start,title in [(target,base,'稳定版'),(dev,stable,'开发分支（只读）')]:
        lines+=['## '+title+'提交记录']
        for line in git('log','--format=%h %s',start+'..'+end).splitlines():
            lines.append('    '+line[:240])
    lines += ['## 已审查但未完成迁移的范围']
    lines.extend('    '+item for item in lock.get('deferred',[]))
    lines.extend('    '+item for item in lock.get('candidate',{}).get('unresolved',[]))
    lines += ['## 开发分支文件变动（不自动移植）']
    for path in git('diff','--no-renames','--name-only',stable,dev).splitlines():
        lines.append('    '+classify(path,lock['custom'])+'  '+path)
    paths=git('diff','--no-renames','--name-only',base,target).splitlines()
    affected = [p for p in paths if p.startswith(('HMCLCore/src/main/', 'HMCLBoot/src/main/'))
                or re.search(r'/hmcl/(game|java)/|/NativePatcher[.]java$|libs[.]versions[.]toml$',p)]
    lines += ['## EXE 启动适配检查']
    if affected:
        lines += [f'有 {len(affected)} 个相关文件。核对标准模式的运行时选择和整合包还原。',
                  '核对 CompatPackage、Win32 清单、Java 上下限、类路径和加载器参数。',
                  '若涉及协议，必须重建外壳并执行 direct.yml 中的 Windows 测试。']
        lines.extend('    '+p for p in affected)
    else:
        lines += ['未发现启动相关模块变化。']
    lines+=['## 文件分类', '']
    def snapshot(rev):
        return {line.split('\t',1)[1]: line for line in git('ls-tree','-r',rev,'--','HMCLCore','HMCLBoot').splitlines() if '\t' in line}
    before,local_tree,after=(snapshot(rev) for rev in (base,'HEAD',target)) if paths else ({},{},{})
    plan=[]
    unresolved=[]
    for path in paths:
        kind=classify(path,lock['custom'])
        if kind=='内核候选':
            old=before.get(path,'')
            local=local_tree.get(path,'')
            new=after.get(path,'')
            if local==new: kind='已一致'
            elif old!=local or not new.startswith('100644 blob ') or Path(path).resolve()!=Path.cwd()/path:
                kind='冲突、删除或特殊文件，保留本地'
                unresolved.append(path)
            else: plan.append(path)
        elif path.startswith(('HMCLCore/','HMCLBoot/')):
            unresolved.append(path)
        lines.append(f'    {kind}  {path}')
    lines+=['',f'候选 {len(plan)} 项，内核待审核 {len(unresolved)} 项。未通过测试的改动不得合并。']
    if not plan or not opt.prepare:
        write_report(lines)
        output(changed='false',tag=tag,target=target)
        return
    if git('status','--porcelain','--untracked-files=no'):
        raise RuntimeError('Use a clean checkout')
    for p in plan:
        if not git('ls-tree','HEAD','--',p) and os.path.lexists(p):
            raise RuntimeError('Untracked path conflict: '+p)
    git('restore','--source='+target,'--staged','--worktree','--',*plan)
    unresolved=sorted(set(unresolved+lock.get('candidate',{}).get('unresolved',[]))-set(plan))
    lock['candidate']={'source':target,'tag':tag,'date':date,'files':plan,'unresolved':unresolved,'checkExe':bool(affected)}
    LOCK.write_text(json.dumps(lock,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    git('add','--',str(LOCK))
    if set(git('diff','--cached','--name-only').splitlines())!=set(plan+[str(LOCK)]):
        raise RuntimeError('Unexpected candidate files')
    tree=git('write-tree')
    output(changed='true',tag=tag,target=target,date=date,tree=tree,branch='sync/hmcl-'+tag[1:]+'-'+short(target))
    write_report(lines)

if __name__=='__main__':
    main()
