#!/usr/bin/env python3
"""Local feature runner; standard library only. Trusted commands; not a sandbox."""
import argparse
import contextlib
import datetime as dt
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

PLAN = 'development/development-plan.json'
STATE = 'development/development-state.json'
FEATURE = re.compile(r'FEAT-[0-9]{3,}\Z')
AC = re.compile(r'AC-[0-9]{3,}\Z')
CHECK = re.compile(r'[A-Za-z0-9_-]+\Z')

class PipelineError(Exception):
    pass

def require(condition, message):
    if not condition:
        raise PipelineError(message)

def now():
    return dt.datetime.now(dt.timezone.utc).isoformat()

def load(path):
    try:
        return json.loads(path.read_text(encoding='utf-8'))
    except (OSError, ValueError) as e:
        raise PipelineError(f'{path}: {e}') from e

def atomic_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temp = tempfile.mkstemp(prefix='.tmp-', dir=path.parent)
    try:
        with os.fdopen(fd, 'w', encoding='utf-8') as f:
            json.dump(data, f, indent=2, ensure_ascii=False)
            f.write('\n'); f.flush(); os.fsync(f.fileno())
        os.replace(temp, path)
    finally:
        if os.path.exists(temp): os.unlink(temp)

def nonempty(x):
    return isinstance(x, str) and bool(x.strip())

def match(x, pattern):
    return isinstance(x, str) and pattern.fullmatch(x) is not None

def argv_ok(x):
    return isinstance(x, list) and bool(x) and all(nonempty(v) and '\x00' not in v for v in x)

def ids_ok(x, pattern):
    return isinstance(x, list) and all(match(v, pattern) for v in x) and len(x) == len(set(x))

def plan_validate(root):
    p = load(root / PLAN)
    require(isinstance(p, dict) and set(p) == {'schema_version','project','baseline_id','features'}, 'Invalid plan fields')
    require(type(p['schema_version']) is int and p['schema_version']==2 and nonempty(p['project']) and nonempty(p['baseline_id']), 'Invalid plan metadata')
    require(isinstance(p['features'], list) and p['features'], 'Plan requires features')
    features, acceptance = {}, set()
    mandatory={'id','name','specification','spec_status','priority','depends_on','acceptance_ids','checks','ui_required','ux_acceptance_ids'}
    for f in p['features']:
        require(isinstance(f, dict) and mandatory <= set(f) <= mandatory|{'blocker_reason'}, 'Invalid feature fields')
        fid=f['id']
        require(match(fid, FEATURE) and fid not in features, f'Invalid or duplicate feature: {fid}')
        require(nonempty(f['name']) and type(f['priority']) is int and f['priority']>=0, f'{fid}: invalid name or priority')
        spec=f'specifications/features/{fid}.md'
        require(f['specification']==spec and (root/spec).is_file() and (root/spec).resolve().is_relative_to(root) and (root/spec).stat().st_size>0, f'{fid}: missing or invalid specification path')
        require(f['spec_status'] in ('ready','blocked'), f'{fid}: invalid spec status')
        if 'blocker_reason' in f: require(nonempty(f['blocker_reason']),f'{fid}: invalid blocker_reason')
        if f['spec_status']=='blocked': require(nonempty(f.get('blocker_reason')),f'{fid}: blocked reason required')
        require(ids_ok(f['depends_on'], FEATURE), f'{fid}: invalid dependencies')
        require(ids_ok(f['acceptance_ids'], AC) and not acceptance.intersection(f['acceptance_ids']), f'{fid}: invalid or duplicate acceptance IDs')
        require(type(f['ui_required']) is bool and ids_ok(f['ux_acceptance_ids'], AC) and set(f['ux_acceptance_ids']) <= set(f['acceptance_ids']), f'{fid}: invalid UI classification or UX acceptance IDs')
        require(f['ui_required'] or not f['ux_acceptance_ids'], f'{fid}: non-UI feature cannot have UX ACs')
        if f['ui_required'] and f['spec_status']=='ready':
            require(f['ux_acceptance_ids'], f'{fid}: UI feature requires UX acceptance IDs')
            for name in ('design-system.md','design-tokens.json','navigation.md','component-library.md','interaction-patterns.md','form-standards.md','error-handling.md','accessibility.md','responsive-design.md'):
                path=root/'specifications/ux-ui'/name
                require(path.is_file() and path.stat().st_size>0 and path.resolve().is_relative_to(root), f'{fid}: missing UX artifact {name}')
            tokens=load(root/'specifications/ux-ui/design-tokens.json')
            require(isinstance(tokens,dict) and bool(tokens),f'{fid}: design tokens must be a nonempty object')
        acceptance.update(f['acceptance_ids'])
        require(isinstance(f['checks'], list), f'{fid}: checks must be an array')
        checks=set()
        for c in f['checks']:
            require(isinstance(c,dict) and set(c)=={'id','argv'} and match(c['id'], CHECK) and c['id'] not in checks and argv_ok(c['argv']), f'{fid}: invalid or duplicate check')
            checks.add(c['id'])
        if f['spec_status']=='ready':
            require(bool(f['checks']) and bool(f['acceptance_ids']), f'{fid}: ready feature must have checks and acceptance IDs')
            body=(root/spec).read_text(encoding='utf-8')
            require(all(re.search(r'(?<![A-Za-z0-9-])'+re.escape(a)+r'(?![A-Za-z0-9-])',body) for a in f['acceptance_ids']),f'{fid}: acceptance ID missing from specification')
        features[fid]=f
    for fid,f in features.items():
        require(all(d in features and d!=fid for d in f['depends_on']),f'{fid}: unknown/self dependency')
    remaining=set(features); visited=set()
    while remaining:
        eligible={fid for fid in remaining if set(features[fid]['depends_on'])<=visited}
        require(eligible,'Cyclic dependency graph')
        visited.update(eligible); remaining-=eligible
    require((root/'AGENTS.md').is_file(), 'Missing AGENTS.md')
    return p,features

def baseline(root):
    """Fingerprint immutable inputs, including every file under specifications."""
    paths=[root/PLAN, root/'AGENTS.md'] + sorted((root/'specifications').rglob('*')) + sorted((root/'.agents').rglob('*')) + sorted(p for p in (root/'pipeline').rglob('*') if '__pycache__' not in p.parts)
    h=hashlib.sha256()
    for path in paths:
        require(not path.is_symlink() and path.resolve().is_relative_to(root), f'Symlink/outside baseline: {path}')
        if not path.is_file(): continue
        label=path.relative_to(root).as_posix().encode(); content=path.read_bytes()
        h.update(len(label).to_bytes(8,'big')); h.update(label)
        h.update(len(content).to_bytes(8,'big')); h.update(content)
    return h.hexdigest()

def state_load(root,p,features):
    s=load(root/STATE)
    require(isinstance(s,dict) and s.get('schema_version')==2 and s.get('baseline_id')==p['baseline_id'] and s.get('baseline_sha256')==baseline(root), 'Baseline changed or invalid state; reconcile before execution')
    fs=s.get('features')
    require(isinstance(fs,dict) and set(fs)==set(features),'State feature IDs differ from plan')
    for fid,x in fs.items():
        require(isinstance(x,dict) and x.get('status') in ('pending','running','done','blocked') and type(x.get('attempts')) is int and x['attempts']>=0 and isinstance(x.get('history'),list),f'{fid}: invalid state')
        if x['status']=='done':
            require(features[fid]['spec_status']=='ready' and all(fs[d].get('status')=='done' for d in features[fid]['depends_on']),f'{fid}: inconsistent completed state')
    return s

def select(features,s):
    items=[f for fid,f in features.items() if f['spec_status']=='ready' and s['features'][fid]['status']=='pending' and all(s['features'][d]['status']=='done' for d in f['depends_on'])]
    return min(items,key=lambda f:(f['priority'],f['id'])) if items else None

def save(root,s):
    s['updated_at']=now(); atomic_json(root/STATE,s)

@contextlib.contextmanager
def lock(root):
    path=root/'development/.pipeline.lock'
    path.parent.mkdir(parents=True,exist_ok=True)
    try: fd=os.open(path, os.O_CREAT|os.O_EXCL|os.O_WRONLY, 0o600)
    except FileExistsError as e: raise PipelineError(f'Lock exists: {path}. Verify no active process before recovery.') from e
    try:
        with os.fdopen(fd,'w') as f: f.write(str(os.getpid()))
        yield
    finally: path.unlink(missing_ok=True)

def invoke(argv,root,log,timeout,env=None):
    with log.open('wb') as out:
        try:
            proc=subprocess.run(argv,cwd=root,env=env,stdout=out,stderr=subprocess.STDOUT,timeout=timeout,stdin=subprocess.DEVNULL,check=False)
            return proc.returncode
        except subprocess.TimeoutExpired:
            out.write(b'\nPIPELINE: command timed out\n'); return 124
        except OSError as e:
            out.write(f'\nPIPELINE: {e}\n'.encode()); return 127

def agent(root,f,folder,role,argv,timeout,previous,candidate=None):
    report=folder/f'{role}.json'; prompt=folder/f'{role}-prompt.md'
    role_name={'coder':'coding-agent','reviewer':'qa-reviewer','code-reviewer':'code-reviewer','ux-reviewer':'ux-ui-expert'}[role]
    prior=f'Previous attempt evidence: {previous}.\n' if previous else ''
    prompt.write_text(f'''# {role_name}: {f['id']} — {f['name']}
Read your installed {role_name} skill and shared-protocol skill, AGENTS.md, the full approved specification at {f['specification']} and relevant canonical references. Work only on this feature. Required acceptance IDs: {', '.join(f['acceptance_ids'])}. Prerequisites: {', '.join(f['depends_on']) or 'none'}.
UI required: {f['ui_required']}. UX acceptance IDs: {', '.join(f['ux_acceptance_ids']) or 'none'}.
{prior}Current attempt evidence folder: {folder.relative_to(root)}. {'Review actual changes against pre-feature Git baseline, coder.json and check logs; do not modify implementation or other reports. Read pipeline/templates/review-contract.md. Candidate SHA: '+str(candidate) if role!='coder' else 'Implement and test the feature; preserve approved specs and plan.'}
Write the required {role} JSON report to {report}. Do not edit development state. Report actual evidence, never fabricate results. Stop after the report.
''',encoding='utf-8')
    env=os.environ.copy(); env.update(PIPELINE_ROOT=str(root),PIPELINE_FEATURE_ID=f['id'],PIPELINE_ROLE=role,PIPELINE_PROMPT_FILE=str(prompt),PIPELINE_REPORT_FILE=str(report),PIPELINE_CANDIDATE_SHA256=candidate or '')
    rc=invoke(argv,root,folder/f'{role}.log',timeout,env)
    if rc!=0: return None,f'{role} exit {rc}'
    try: result=load(report)
    except PipelineError as e: return None,f'{role} report missing/invalid: {e}'
    if not isinstance(result,dict) or result.get('feature_id')!=f['id']: return None,f'{role} report feature mismatch'
    return result,None

def coder_ok(r):
    return r.get('verdict')=='implemented' and nonempty(r.get('summary')) and isinstance(r.get('changed_files'),list) and all(nonempty(x) for x in r['changed_files'])

CODE_CHECKS={'correctness','architecture','security','data_integrity','performance','maintainability','tests','regression'}
UX_CHECKS={'visual','responsive','interactions','error_handling','accessibility','console'}

def candidate_hash(root):
    """Hash tracked and nonignored untracked candidate files (including deletions).
    Reports/state are excluded; Git ignored files are outside this guard. Fixture
    workspaces without Git use a filesystem walk. Not a security sandbox.
    """
    if (root/'.git').exists():
        try:
            raw=subprocess.check_output(['git','ls-files','-z','--cached','--others','--exclude-standard'],cwd=root)
            names={os.fsdecode(n) for n in raw.split(b'\0') if n}
        except (OSError,subprocess.CalledProcessError) as e:
            raise PipelineError(f'Cannot fingerprint Git workspace: {e}') from e
    else:
        names={p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file() or p.is_symlink()}
    h=hashlib.sha256()
    for name in sorted(names):
        if name.startswith(('development/reports/','.git/')) or name in (STATE,'development/native-progress.json','development/.pipeline.lock') or '__pycache__' in Path(name).parts: continue
        p=root/name
        require(not p.is_symlink() and p.resolve().is_relative_to(root), f'Unsupported candidate symlink/path: {name}')
        # Git submodules are unsupported by this conservative fingerprint.
        require(not p.is_dir(),f'Unsupported candidate directory/submodule: {name}')
        h.update(name.encode('utf-8',errors='surrogateescape')+b'\0')
        h.update(b'file'+hashlib.sha256(p.read_bytes()).digest() if p.is_file() else b'missing')
    return h.hexdigest()

def entries_ok(entries,expected,optional_na=()):
    if not isinstance(entries,list): return False
    if not all(isinstance(x,dict) and nonempty(x.get('id')) and nonempty(x.get('evidence')) and (x.get('status')=='pass' or (x.get('status')=='not_applicable' and x['id'] in optional_na)) for x in entries): return False
    return sorted(x['id'] for x in entries)==sorted(expected)

def image_ok(path):
    if not path.is_file() or path.stat().st_size<24: return False
    with path.open('rb') as f: header=f.read(12)
    return (path.suffix.lower()=='.png' and header.startswith(b'\x89PNG\r\n\x1a\n')) or (path.suffix.lower() in ('.jpg','.jpeg') and header.startswith(b'\xff\xd8\xff')) or (path.suffix.lower()=='.webp' and header[:4]==b'RIFF' and header[8:12]==b'WEBP')

def screenshots_ok(root,folder,items):
    if not isinstance(items,list): return False
    views=set(); paths=set()
    for x in items:
        if not isinstance(x,dict) or not all(nonempty(x.get(k)) for k in ('path','viewport','scenario','observation')): return False
        rel=Path(x['path']); p=root/rel
        if rel.is_absolute() or '..' in rel.parts or p.is_symlink() or not p.resolve().is_relative_to(folder.resolve()) or not image_ok(p) or p.resolve() in paths: return False
        if x['viewport'] not in ('desktop','mobile'): return False
        views.add(x['viewport']); paths.add(p.resolve())
    return views=={'desktop','mobile'}

def review_ok(r,f,role,candidate,root,folder):
    roles={'reviewer':'qa-reviewer','code-reviewer':'code-reviewer','ux-reviewer':'ux-ui-expert'}
    if not isinstance(r,dict) or r.get('feature_id')!=f['id'] or r.get('reviewer')!=roles[role] or r.get('candidate_sha256')!=candidate or r.get('verdict')!='pass': return False
    findings=r.get('findings')
    if not isinstance(findings,list) or not all(isinstance(x,dict) and x.get('severity') in ('minor','suggestion') and all(nonempty(x.get(k)) for k in ('location','evidence','impact','remediation')) and (role!='code-reviewer' or nonempty(x.get('id'))) for x in findings): return False
    if role=='reviewer': return entries_ok(r.get('acceptance'),f['acceptance_ids'])
    if role=='code-reviewer': return entries_ok(r.get('checks'),CODE_CHECKS,{'data_integrity','performance'})
    return entries_ok(r.get('acceptance'),f['ux_acceptance_ids']) and entries_ok(r.get('checks'),UX_CHECKS) and screenshots_ok(root,folder,r.get('screenshots'))

def run_feature(root,s,f,coder,reviewer,code_reviewer,ux_reviewer,max_attempts,timeout):
    fid=f['id']; x=s['features'][fid]; previous=x['history'][-1].get('folder') if x['history'] else None
    for _ in range(max_attempts):
        x['status']='running'; x['attempts']+=1
        folder=root/'development/reports'/fid/f"attempt-{x['attempts']:04d}"
        folder.mkdir(parents=True,exist_ok=False)
        record={'attempt':x['attempts'],'folder':folder.relative_to(root).as_posix(),'started_at':now(),'checks':[],'result':'running'}
        x['history'].append(record); save(root,s)
        print(f"{fid}: attempt {x['attempts']}",flush=True)
        reason=None; terminal=False
        try:
            r,reason=agent(root,f,folder,'coder',coder,timeout,previous)
            if reason is None and not coder_ok(r):
                terminal=r.get('verdict')=='blocked'
                reason='Coder reported blocked' if terminal else 'Coder report failed contract'
            require(baseline(root)==s['baseline_sha256'],'Approved specification baseline was modified')
            if reason is None:
                for c in f['checks']:
                    rc=invoke(c['argv'],root,folder/f"check-{c['id']}.log",timeout)
                    record['checks'].append({'id':c['id'],'argv':c['argv'],'exit_code':rc})
                failed=[c['id'] for c in record['checks'] if c['exit_code']!=0]
                if failed: reason='Failed checks: '+', '.join(failed)
            require(baseline(root)==s['baseline_sha256'],'Approved specification baseline was modified')
            if reason is None:
                candidate=candidate_hash(root); record['candidate_sha256']=candidate; record['reviews']=[]
                protected={p:hashlib.sha256(p.read_bytes()).digest() for p in folder.iterdir() if p.is_file()}
                roles=[('code-reviewer',code_reviewer),('reviewer',reviewer)]
                if f['ui_required']: roles.append(('ux-reviewer',ux_reviewer))
                for role,adapter in roles:
                    r,reason=agent(root,f,folder,role,adapter,timeout,previous,candidate)
                    require(baseline(root)==s['baseline_sha256'],'Approved specification baseline was modified')
                    require(candidate_hash(root)==candidate,f'{role} modified reviewed candidate; all reviews invalid')
                    require(all(p.is_file() and hashlib.sha256(p.read_bytes()).digest()==h for p,h in protected.items()),f'{role} modified prior evidence; all reviews invalid')
                    if reason is None and not review_ok(r,f,role,candidate,root,folder):
                        terminal=r.get('verdict')=='blocked'; reason=f'{role} review gate did not pass'
                    record['reviews'].append({'role':role,'result':'pass' if reason is None else 'fail','reason':reason})
                    if reason is not None: break
                    protected.update({p:hashlib.sha256(p.read_bytes()).digest() for p in folder.rglob('*') if p.is_file()})
                if reason is None:
                    require(all(review_ok(load(folder/f'{role}.json'),f,role,candidate,root,folder) for role,_ in roles),'Final review evidence invalid')
            require(baseline(root)==s['baseline_sha256'],'Approved specification baseline was modified')
        except PipelineError as e:
            reason=str(e); terminal=True
        record['finished_at']=now(); record['result']='pass' if reason is None else 'fail'; record['reason']=reason
        atomic_json(folder/'result.json',record)
        if reason is None:
            x['status']='done'; x['reason']=None; save(root,s); print(f'{fid}: DONE',flush=True); return True
        x['status']='blocked' if terminal else 'pending'; x['reason']=reason; save(root,s)
        print(f'{fid}: {reason}',flush=True); previous=record['folder']
        if terminal: break
    x['status']='blocked'; save(root,s); return False

def adapter_arg(raw):
    try: val=json.loads(raw)
    except ValueError as e: raise argparse.ArgumentTypeError('Expected JSON argv array') from e
    if not argv_ok(val): raise argparse.ArgumentTypeError('Expected nonempty JSON argv array of strings')
    return val

def positive(raw):
    n=int(raw)
    if n<1: raise argparse.ArgumentTypeError('Must be positive')
    return n

def main(argv=None):
    ap=argparse.ArgumentParser(description=__doc__); ap.add_argument('--root',default='.')
    sub=ap.add_subparsers(dest='command',required=True)
    for c in ('validate','init','next','status','fingerprint'): sub.add_parser(c)
    verify=sub.add_parser('verify-reviews'); verify.add_argument('feature'); verify.add_argument('folder'); verify.add_argument('candidate')
    run=sub.add_parser('run'); run.add_argument('--coder',required=True,type=adapter_arg); run.add_argument('--reviewer',required=True,type=adapter_arg,help='Independent functional QA adapter'); run.add_argument('--code-reviewer',required=True,type=adapter_arg); run.add_argument('--ux-reviewer',type=adapter_arg); run.add_argument('--max-features',type=positive,default=10); run.add_argument('--max-attempts',type=positive,default=3); run.add_argument('--timeout',type=positive,default=900)
    reset=sub.add_parser('reset'); reset.add_argument('feature'); reset.add_argument('--reason',required=True)
    a=ap.parse_args(argv); root=Path(a.root).resolve()
    try:
        p,features=plan_validate(root)
        if a.command=='validate': print(f'Structural validation passed: {len(features)} features; semantic approval not verified.'); baseline(root); return 0
        if a.command=='fingerprint': print(candidate_hash(root)); return 0
        if a.command=='verify-reviews':
            require(a.feature in features,'Unknown feature'); f=features[a.feature]; folder=(root/a.folder).resolve()
            require(folder.is_relative_to((root/'development/reports'/a.feature).resolve()) and folder.is_dir(),'Invalid attempt folder')
            require(candidate_hash(root)==a.candidate,'Candidate changed since review started')
            roles=['code-reviewer','reviewer']+(['ux-reviewer'] if f['ui_required'] else [])
            for role in roles:
                require(review_ok(load(folder/f'{role}.json'),f,role,a.candidate,root,folder),f'{role}: review gate failed')
            print('Required review report contracts passed for current candidate; command evidence and actual review truth not verified.'); return 0
        with lock(root):
            if a.command=='init':
                require(not (root/STATE).exists(),'State already exists; will not overwrite')
                s={'schema_version':2,'baseline_id':p['baseline_id'],'baseline_sha256':baseline(root),'features':{fid:{'status':'pending','attempts':0,'history':[],'reason':None} for fid in features}}
                save(root,s); print('State initialized; no feature marked done.'); return 0
            s=state_load(root,p,features)
            if a.command=='status':
                print(json.dumps({fid:{'spec_status':features[fid]['spec_status'],'status':x['status'],'attempts':x['attempts'],'reason':x['reason'] or features[fid].get('blocker_reason')} for fid,x in s['features'].items()},indent=2)); return 0
            if a.command=='reset':
                require(a.feature in features and nonempty(a.reason),'Unknown feature or empty reason')
                x=s['features'][a.feature]
                require(features[a.feature]['spec_status']=='ready' and x['status'] in ('running','blocked'),'Only runtime blocked/interrupted ready features can be reset')
                x['status']='pending'; x['reason']='Reset: '+a.reason; x.setdefault('resets',[]).append({'at':now(),'reason':a.reason}); save(root,s); return 0
            require(not any(x['status']=='running' for x in s['features'].values()),'Interrupted feature; inspect and explicitly reset')
            if a.command=='next':
                f=select(features,s); print(json.dumps(f,indent=2)); return 0 if f or all(x['status']=='done' for x in s['features'].values()) else 2
            require(a.ux_reviewer or not any(f['ui_required'] and f['spec_status']=='ready' and s['features'][f['id']]['status']!='done' for f in features.values()),'UI work requires --ux-reviewer adapter')
            for _ in range(a.max_features):
                require(baseline(root)==s['baseline_sha256'],'Baseline changed; stop execution')
                f=select(features,s)
                if not f: break
                run_feature(root,s,f,a.coder,a.reviewer,a.code_reviewer,a.ux_reviewer,a.max_attempts,a.timeout)
                require(baseline(root)==s['baseline_sha256'],'Baseline changed; stop execution')
            if all(x['status']=='done' for x in s['features'].values()): print('All feature gates passed; not a production release claim.'); return 0
            if select(features,s): print('Feature limit reached; eligible work remains.'); return 0
            print('No eligible feature remains; unresolved blocked/waiting work.'); return 2
    except (PipelineError,OSError,ValueError) as e:
        print(f'Pipeline error: {e}',file=sys.stderr); return 2

if __name__=='__main__': sys.exit(main())
