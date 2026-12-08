"""Execute the production Java-generated color scripts against a deterministic storage fixture."""
from pathlib import Path
import subprocess,tempfile,json
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe'
with tempfile.TemporaryDirectory() as d:
    d=Path(d);h=d/'Probe.java';h.write_text('''package org.calibreport.probe; public class Probe {public static void main(String[] a){System.out.println(GlobalReaderColors.readScript());System.out.println(GlobalReaderColors.writeScript("shuheng-night",null,false));System.out.println(GlobalReaderColors.writeScript("shuheng-app",null,true));System.out.println(GlobalReaderColors.writeScript("shuheng-custom","#ffffff,#222222,#557799",false));}}''')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(d),str(j/'AppColors.java'),str(j/'GlobalReaderColors.java'),str(h)],check=True)
    scripts=subprocess.check_output(['java','-cp',str(d),'org.calibreport.probe.Probe'],text=True).splitlines()
    code='const scripts='+json.dumps(scripts)+';\n'+'''
const assert=require('node:assert/strict');let location={origin:'https://appassets.androidplatform.net',pathname:'/__library_backup__'};
const k='shuheng.flow.appearance.v1',a=k+'.'+'a'.repeat(64),b=k+'.'+'b'.repeat(64),other='shuheng.reader.presets.v1';
const store=new Map();let reject=null;
const localStorage={get length(){return store.size},key:i=>[...store.keys()][i],getItem:k=>store.get(k)??null,setItem:(k,v)=>{if(k===reject)throw Error('quota');store.set(k,String(v))},removeItem:k=>store.delete(k)};
const run=i=>eval(scripts[i]);const get=k=>JSON.parse(store.get(k));
assert.deepEqual(run(0),{theme:'shuheng-app',colors:'',overrides:0});assert.equal(run(1),true);assert.equal(get(k).theme,'shuheng-night');assert.equal(get(k).font,'思源宋体 CN VF');assert.equal(get(k).left,18);
const global={...get(k),size:26,han:'宋体',userCSS:'body { text-indent:2em; }'};store.set(k,JSON.stringify(global));
store.set(a,JSON.stringify({...global,size:19,theme:'shuheng-white'}));store.set(b,JSON.stringify({...global,size:31,theme:'shuheng-custom',customColors:['#ffffff','#222222','#557799']}));store.set(other,'{ "palettes": [] }');
assert.equal(run(0).overrides,2);assert.equal(run(3),true);assert.equal(get(k).theme,'shuheng-custom');assert.deepEqual(get(k).customColors,['#ffffff','#222222','#557799']);assert.equal(get(k).size,26);assert.equal(get(a).theme,'shuheng-white');
const snapshot=new Map(store);reject=b;assert.equal(run(2),false);assert.deepEqual(store,snapshot);reject=null;assert.equal(run(2),true);assert.equal(run(0).overrides,0);for(const x of [k,a,b]){assert.equal(get(x).theme,'shuheng-app');assert.equal(get(x).customColors,null);assert.equal(get(x).han,'宋体');assert.equal(get(x).userCSS,global.userCSS);}assert.equal(get(a).size,19);assert.equal(get(b).size,31);assert.equal(store.get(other),snapshot.get(other));
const safe=new Map(store);location.origin='https://example.com';assert.equal(run(2),false);assert.equal(run(0),null);assert.deepEqual(store,safe);location.origin='https://appassets.androidplatform.net';location.pathname='/continuous-reader';assert.equal(run(1),true);assert.equal(get(a).theme,'shuheng-app');
store.set(b,'bad');const broken=new Map(store);assert.equal(run(2),false);assert.deepEqual(store,broken);console.log('PASS global color read/write, independent book overrides, all-book follow, unchanged formatting/presets, rollback and origin guard');
'''
    f=d/'test.js';f.write_text(code,encoding='utf8');subprocess.run(['node',str(f)],check=True)
s=(j/'MainActivity.java').read_text();assert 'appRoot.addView(panel,new FrameLayout.LayoutParams(-1,-1))' in s;assert 'if(managementPage!=null){if(!importing)backManagement();return;}' in s;assert s.count('"/__color_management__".equals(')==2;assert 'if(!reading){persistReadingSessions(false);recreate();return;}' in s;assert 'if(shelfThemeDirty){shelfThemeDirty=false;persistReadingSessions(false);recreate();return;}' in s
assert 'if(managementPage!=null)appRoot.removeView(managementPage)' in s
print('PASS native page and primary/reference route integration checks (static)')
