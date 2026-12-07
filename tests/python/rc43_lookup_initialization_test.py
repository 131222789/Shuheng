"""Compile the production callback and initialization order with a minimal TextView fixture.
This tests Java definite assignment and callback behavior, not Android rendering.
"""
from pathlib import Path
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
s = (root / 'app/src/main/java/org/calibreport/probe/LookupPanel.java').read_text(encoding='utf-8')
field = re.search(r'private final TextView status;', s).group()
init = re.search(r'status=new TextView\(activity\);', s)
hint = re.search(r'final Runnable handleHint=[^\n]+', s)
assert init and hint and init.start() < hint.start(), 'status must be initialized before capture'
# Include the entire production lambda (including nested delayed lambda).
assert '1600' in hint.group()
fixture = '''public class LookupInitProbe {
    static class TextView {
        CharSequence text="original"; Runnable delayed;
        TextView(Object activity) {}
        CharSequence getText(){return text;}
        void setText(CharSequence value){text=value;}
        boolean postDelayed(Runnable r,long millis){if(millis!=1600)throw new AssertionError();delayed=r;return true;}
    }
    FIELD
    private boolean disposed;
    private final Runnable callback;
    LookupInitProbe(Object activity){
        BODY
        callback=handleHint;
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        LookupInitProbe p=new LookupInitProbe(new Object());
        p.callback.run();check("拖动调整高度".contentEquals(p.status.getText()));
        p.status.delayed.run();check("original".contentEquals(p.status.getText()));
        p.callback.run();p.status.setText("new result");p.status.delayed.run();check("new result".contentEquals(p.status.getText()));
        p.callback.run();p.disposed=true;p.status.delayed.run();check("拖动调整高度".contentEquals(p.status.getText()));
        p.status.setText("closed");p.callback.run();check("closed".contentEquals(p.status.getText()));
        System.out.println("PASS hint display, restoration, result change and disposed guard (typed fixture)");
    }
}
'''.replace('FIELD',field)
with tempfile.TemporaryDirectory() as d:
    p=Path(d)/'LookupInitProbe.java'
    cmd=['javac','-J-Duser.language=en','-J-Duser.country=US','-encoding','UTF-8','-d',d,str(p)]
    p.write_text(fixture.replace('BODY',hint.group()+'\n'+init.group()),encoding='utf-8')
    bad=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8',errors='replace')
    assert bad.returncode!=0 and 'variable status might not have been initialized' in bad.stderr,bad.stderr
    print('PASS original definite-assignment error reproduced',flush=True)
    p.write_text(fixture.replace('BODY',init.group()+'\n'+hint.group()),encoding='utf-8')
    subprocess.run(cmd,check=True)
    subprocess.run(['java','-cp',d,'LookupInitProbe'],check=True)
