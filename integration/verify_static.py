from pathlib import Path
import hashlib,json,subprocess,xml.etree.ElementTree as ET
root=Path.cwd(); main=root/'app/src/main'
for path in main.rglob('*.xml'): ET.parse(path)
c=json.loads((main/'assets/model_contract.json').read_text(encoding='utf8'))
assert hashlib.sha256((main/'assets/olive_model.tflite').read_bytes()).hexdigest()==c['sha256']
assert c['input']['shape']==[1,3,960,960] and c['output']['shape']==[1,6,18900]
assert (main/'assets/labels.txt').read_text(encoding='utf8').splitlines()==['saine','defectueuse']
for name in ['model','data','util']:
 assert not subprocess.check_output(['git','diff','--','app/src/main/java/com/example/zitounaproject/'+name])
print('XML valides, contrat et SHA256 B corrects, model/data/util inchanges.')
