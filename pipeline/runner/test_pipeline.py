import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

RUNNER=Path(__file__).with_name('pipeline.py').resolve()
ADAPTER='''import json, os
from pathlib import Path
root=Path(os.environ['PIPELINE_ROOT']); fid=os.environ['PIPELINE_FEATURE_ID']; role=os.environ['PIPELINE_ROLE']; target=Path(os.environ['PIPELINE_REPORT_FILE']); mode=__import__('sys').argv[1]
assert Path(os.environ['PIPELINE_PROMPT_FILE']).is_file()
if role=='coder':
    p=root/(fid+'.txt'); p.write_text('broken' if mode=='bad-check' else 'working')
    if mode=='mutate': (root/'AGENTS.md').write_text('unauthorized edit')
    result={'feature_id':fid,'verdict':'blocked' if mode=='blocked' else 'implemented','summary':'demo implementation','changed_files':[p.name]}
else:
    assert (target.parent/'coder.json').is_file()
    assert (target.parent/'check-test.log').is_file()
    assert (root/(fid+'.txt')).read_text()=='working'
    roles={'reviewer':'qa-reviewer','code-reviewer':'code-reviewer','ux-reviewer':'ux-ui-expert'}
    result={'feature_id':fid,'reviewer':roles[role],'candidate_sha256':os.environ['PIPELINE_CANDIDATE_SHA256'],'verdict':'pass','findings':[]}
    ac={'id':'AC-'+fid.split('-')[1],'status':'pass','evidence':'fixture file contains working'}
    def checks(names): return [{'id':n,'status':'pass','evidence':'synthetic fixture evidence'} for n in names.split()]
    if role=='code-reviewer':
        result['checks']=checks('correctness architecture security data_integrity performance maintainability tests regression')
        if mode=='code-fail': result['findings']=[{'id':'CR-1','severity':'critical','location':'fixture','evidence':'demo issue','impact':'demo','remediation':'repair'}]
        if mode=='missing-code': result['checks'].pop()
        if mode=='review-mutate': (root/(fid+'.txt')).write_text('reviewer changed it')
        if mode=='wrong-candidate': result['candidate_sha256']='stale'
    elif role=='reviewer':
        result['acceptance']=[ac]
        if mode=='review-fail': result['findings']=[{'severity':'major','location':'fixture','evidence':'demo issue','impact':'demo','remediation':'repair'}]
        if mode=='missing-ac': result['acceptance']=[]
    else:
        result['acceptance']=[ac]; result['checks']=checks('visual responsive interactions error_handling accessibility console'); result['screenshots']=[]
        import base64
        for view in ('desktop','mobile'):
            if mode=='missing-screenshot' and view=='mobile': continue
            path=target.parent/(view+'.png'); path.write_bytes(base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII='))
            result['screenshots'].append({'path':path.relative_to(root).as_posix(),'viewport':view,'scenario':'synthetic test','observation':'mock evidence only'})
        if mode=='ux-fail': result['verdict']='fail'
        if mode=='ux-blocked': result['verdict']='blocked'
target.write_text(json.dumps(result))
'''

class RunnerTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(); self.addCleanup(self.temp.cleanup)
        self.root=Path(self.temp.name); (self.root/'development').mkdir(); (self.root/'specifications/features').mkdir(parents=True)
        (self.root/'AGENTS.md').write_text('Approved fixture baseline'); (self.root/'adapter.py').write_text(ADAPTER)
        self.plan={'schema_version':2,'project':'Fixture','baseline_id':'fixture-1','features':[]}
        for i,deps in [(1,[]),(2,['FEAT-001'])]:
            fid=f'FEAT-{i:03d}'; ac=f'AC-{i:03d}'; spec=f'specifications/features/{fid}.md'; (self.root/spec).write_text(f'# {fid}\n{ac}: fixture file contains working.\n')
            self.plan['features'].append({'id':fid,'name':fid,'specification':spec,'spec_status':'ready','priority':3-i,'depends_on':deps,'acceptance_ids':[ac],'ui_required':False,'ux_acceptance_ids':[],'checks':[{'id':'test','argv':[sys.executable,'-c',f"from pathlib import Path; assert Path('{fid}.txt').read_text()=='working'"]}]})
        self.write_plan()
    def write_plan(self): (self.root/'development/development-plan.json').write_text(json.dumps(self.plan))
    def cli(self,*args,expected=0):
        p=subprocess.run([sys.executable,str(RUNNER),'--root',str(self.root),*args],capture_output=True,text=True,timeout=20)
        self.assertEqual(p.returncode,expected,p.stdout+p.stderr); return p.stdout+p.stderr
    def state(self): return json.loads((self.root/'development/development-state.json').read_text())['features']
    def execute(self,mode='ok',expected=0,limit=10,attempts=2):
        cmd=json.dumps([sys.executable,'adapter.py',mode]); return self.cli('run','--coder',cmd,'--reviewer',cmd,'--code-reviewer',cmd,'--ux-reviewer',cmd,'--max-features',str(limit),'--max-attempts',str(attempts),'--timeout','10',expected=expected)
    def test_dependency_order_and_resume(self):
        self.cli('validate'); self.cli('init'); self.assertEqual(json.loads(self.cli('next'))['id'],'FEAT-001')
        self.execute(limit=1); self.assertEqual(self.state()['FEAT-001']['status'],'done'); self.assertEqual(self.state()['FEAT-002']['status'],'pending')
        self.assertEqual(json.loads(self.cli('next'))['id'],'FEAT-002'); self.execute(); self.assertTrue(all(x['status']=='done' for x in self.state().values())); self.execute(); self.assertEqual(self.state()['FEAT-001']['attempts'],1)
    def test_failed_checks_bounded_and_reset(self):
        self.cli('init'); self.execute('bad-check',expected=2); self.assertEqual(self.state()['FEAT-001']['attempts'],2); self.assertEqual(self.state()['FEAT-001']['status'],'blocked'); self.assertEqual(self.state()['FEAT-002']['status'],'pending')
        self.cli('reset','FEAT-001','--reason','fixture corrected'); self.execute(); self.assertEqual(self.state()['FEAT-001']['attempts'],3)
    def test_review_major_blocks(self):
        self.cli('init'); self.execute('review-fail',expected=2); self.assertEqual(self.state()['FEAT-001']['status'],'blocked'); self.assertEqual(self.state()['FEAT-002']['attempts'],0)
    def test_missing_acceptance_blocks(self):
        self.cli('init'); self.execute('missing-ac',expected=2,attempts=1); self.assertEqual(self.state()['FEAT-001']['status'],'blocked')
    def test_baseline_mutation_stops(self):
        self.cli('init'); self.execute('mutate',expected=2); self.assertEqual(self.state()['FEAT-001']['status'],'blocked'); self.cli('next',expected=2)
    def test_spec_blocked(self):
        self.plan['features'][0].update(spec_status='blocked',blocker_reason='Unresolved policy'); self.write_plan(); self.cli('init'); self.execute(expected=2); self.assertTrue(all(x['attempts']==0 for x in self.state().values()))
    def test_cycle_rejected(self):
        self.plan['features'][0]['depends_on']=['FEAT-002']; self.write_plan(); self.cli('validate',expected=2)
    def test_unknown_dependency_rejected(self):
        self.plan['features'][0]['depends_on']=['FEAT-999']; self.write_plan(); self.cli('validate',expected=2)
    def test_coder_blocked_no_retries(self):
        self.cli('init'); self.execute('blocked',expected=2); self.assertEqual(self.state()['FEAT-001']['attempts'],1)
    def test_no_overwrite_state(self):
        self.cli('init'); self.cli('init',expected=2)

    def ui_plan(self):
        self.plan['features'][0].update(ui_required=True,ux_acceptance_ids=['AC-001']); self.write_plan()
        folder=self.root/'specifications/ux-ui'; folder.mkdir()
        for n in ('design-system.md','navigation.md','component-library.md','interaction-patterns.md','form-standards.md','error-handling.md','accessibility.md','responsive-design.md'):
            (folder/n).write_text('synthetic fixture design')
        (folder/'design-tokens.json').write_text('{"fixture":true}')
    def test_code_critical_blocks(self):
        self.cli('init'); self.execute('code-fail',expected=2,attempts=1); self.assertEqual(self.state()['FEAT-001']['status'],'blocked'); self.assertEqual(self.state()['FEAT-002']['attempts'],0)
    def test_missing_code_dimension_blocks(self):
        self.cli('init'); self.execute('missing-code',expected=2,attempts=1); self.assertEqual(self.state()['FEAT-001']['status'],'blocked')
    def test_stale_review_blocks(self):
        self.cli('init'); self.execute('wrong-candidate',expected=2,attempts=1); self.assertEqual(self.state()['FEAT-001']['status'],'blocked')
    def test_reviewer_mutation_blocks(self):
        self.cli('init'); self.execute('review-mutate',expected=2); self.assertEqual(self.state()['FEAT-001']['attempts'],1)
    def test_ui_all_gates(self):
        self.ui_plan(); self.cli('init'); self.execute(limit=1); h=self.state()['FEAT-001']['history'][0]; self.assertEqual([x['role'] for x in h['reviews']],['code-reviewer','reviewer','ux-reviewer']); self.assertEqual(self.state()['FEAT-001']['status'],'done'); self.cli('verify-reviews','FEAT-001',h['folder'],h['candidate_sha256'])
    def test_ui_missing_screenshot(self):
        self.ui_plan(); self.cli('init'); self.execute('missing-screenshot',expected=2,attempts=1); self.assertEqual(self.state()['FEAT-001']['status'],'blocked')
    def test_ui_failure(self):
        self.ui_plan(); self.cli('init'); self.execute('ux-fail',expected=2,attempts=1); self.assertEqual(self.state()['FEAT-001']['status'],'blocked')
    def test_ui_blocked_no_retries(self):
        self.ui_plan(); self.cli('init'); self.execute('ux-blocked',expected=2); self.assertEqual(self.state()['FEAT-001']['attempts'],1)
    def test_ui_missing_adapter(self):
        self.ui_plan(); self.cli('init'); cmd=json.dumps([sys.executable,'adapter.py','ok']); self.cli('run','--coder',cmd,'--reviewer',cmd,'--code-reviewer',cmd,expected=2); self.assertEqual(self.state()['FEAT-001']['attempts'],0)
    def test_ui_missing_design(self):
        self.plan['features'][0].update(ui_required=True,ux_acceptance_ids=['AC-001']); self.write_plan(); self.cli('validate',expected=2)
    def test_ui_missing_ac(self):
        self.ui_plan(); self.plan['features'][0]['ux_acceptance_ids']=[]; self.write_plan(); self.cli('validate',expected=2)
    def test_v1_plan_rejected(self):
        self.plan['schema_version']=1; self.write_plan(); self.cli('validate',expected=2)

if __name__=='__main__': unittest.main()
