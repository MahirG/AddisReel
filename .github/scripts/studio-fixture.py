"""Inject offline data only into the disposable emulator checkout. No network writes."""
import json
from pathlib import Path
src=Path('app/src/main/java/et/addisreel/app')
main=src/'MainActivity.kt'
s=main.read_text()
line=next(x for x in s.splitlines() if 'setContent { AddisReelTheme' in x)
main.write_text(s.replace(line,'        setContent { AddisReelTheme { CreatorPlatinum(onClose={finish()}) } }'))
p=src/'CreatorPlatinum.kt'
s=p.read_text().replace('SecureFlagPolicy.SecureOn','SecureFlagPolicy.SecureOff')
i=s.index('    if(!EmailAccountApi.renew')
j=s.index('private fun studioDateFormat',i)
def fixture(o):
 return 'JSONObject("""'+json.dumps(o,ensure_ascii=False)+'""")'
ep=dict(id='film1',project_id='p',number=1,title='A Letter at Dawn',status='submitted',source_bytes=22152408,review_state='approved',catalog_status='published',series_status='published',catalog_licensed=1,series_licensed=1,rights_valid=1,series_id='dawn',episode_number=1)
later=dict(id='film2',project_id='p',number=2,title='The Promise',status='submitted',source_bytes=14003254,review_state='approved')
eps=[ep,later,dict(id='draft',number=3,title='The Road Home',status='draft',project_id='p')]
routes={
 'path=="/desk/overview"':dict(name="Selam Films",sessions=2,available=125000,pending=34000,reserved=0,entries=[dict(title="Letters from Addis · EP 1",source="Coins",state="settled",gross=150000,fee=25000,date="2026-12-18",ref="demo")]),
 'path==""':dict(displayName='Selam Films',projects=[dict(id='p',title='Letters from Addis',genre='Drama',synopsis='A story of family and second chances.',locked=1)],episodes=eps),
 'path=="/command"':dict(episodes=eps,activity=[]),
 'path=="/intelligence"':dict(episodes=[dict(title=ep['title'],likes=216,comments=35,tracked_viewers=864,completed_viewers=648)]),
 'path.startsWith("/insights")':dict(start=1797109200,current=[dict(id='unique',tracked=354),dict(id='likes',tracked=73),dict(id='comments',tracked=12)]+[dict(id='day-2026-12-'+str(13+i),tracked=v) for i,v in enumerate([20,48,65,38,55,86,94])],previous=[dict(id='unique',tracked=295)]),
 'path.startsWith("/audience")':dict(creator='Selam Films',followers=180),
 'path.startsWith("/social")':dict(comments=[dict(id='sample',body='That last scene stayed with me. When is the next episode?',author='Hana',likes=8)])
}
s=s[:i]+'    when {\n'+'\n'.join('        '+k+' -> '+fixture(v) for k,v in routes.items())+'\n        else -> JSONObject()\n    }\n}\n'+s[j:]
p.write_text(s)
