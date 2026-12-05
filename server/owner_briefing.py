"""Bounded, extractive owner briefing. No model calls or invented conclusions.
Use only completed English translations/transcripts of scoped recent messages.
"""
import re,time

WINDOW_MS=24*60*60*1000
MAX_ROWS=64
TOPICS=(
 ('Requests and decisions',r'\b(approve|approval|confirm|decision|decide|permission|need|please|can you|could you)\b',4),
 ('Opening and staffing',r'\b(open|opens|opening|close|closing|shift|staff|coverage|schedule|tomorrow|absence|appointment|booking)\b',3),
 ('Money and supplies',r'\b(payment|cash|invoice|sales|supplier|stock|inventory|order|delivery|shortage|cost)\b',3),
 ('Problems and deadlines',r'\b(urgent|problem|broken|issue|delay|late|deadline|cancel|complaint|repair|today|emergency)\b',4),
)

def compact(value,limit):
    value=' '.join(str(value or '').split())
    return value if len(value)<=limit else value[:limit-1].rstrip()+'…'

def make_briefing(rows,processed,opaque_id,owner_name='',now_ms=None):
    now_ms=int(time.time()*1000) if now_ms is None else now_ms
    owner=compact(owner_name,60);title=f'Briefing for {owner}' if owner else 'Owner briefing'
    rows=list({r['id']:r for r in rows if now_ms-WINDOW_MS<=r['ts']<=now_ms}.values())[-MAX_ROWS:]
    base={'title':title,'window':'Last 24 hours','as_of_ms':now_ms,'summary':'','topics':'','timeline':'','sources':[], 'caveat':'Extracts selected by operational keywords from recent English translations, not verified decisions or a full AI summary. Check the original messages.'}
    if not rows:
        base.update(summary='No visible text or voice messages in the last 24 hours.',status='no_recent_activity');return base
    ranked=[];pending=0;owner_pattern=r'(?<!\w)'+re.escape(owner)+r'(?!\w)' if owner else None
    for row in rows:
        p=processed(row)
        if not p or p[3]!='ready' or not (p[1] or '').strip():pending+=1;continue
        text=compact(p[1],180)
        tags=[(name,weight) for name,pattern,weight in TOPICS if re.search(pattern,p[1],re.I)]
        addressed=bool(owner_pattern and re.search(owner_pattern,p[1],re.I))
        score=sum(w for _,w in tags)+(8 if addressed else 0)
        ranked.append((score,row['ts'],row['id'],text,[name for name,_ in tags],addressed))
    ranked.sort(key=lambda x:(x[0],x[1],str(x[2])),reverse=True)
    picks=[x for x in ranked if x[0]>0][:3] or ranked[:1]
    if picks:
        base['summary']='\n'.join('“'+x[3]+'”' for x in picks)
        base['topics']=' · '.join(dict.fromkeys(tag for x in picks for tag in x[4]))
        base['sources']=[{'message_id':opaque_id('message',x[2]),'timestamp_ms':x[1],'excerpt':x[3],'owner_mentioned':x[5]} for x in picks]
        base['status']='extracts'
    else:base.update(summary='Recent activity received; English translations are not ready yet.',status='processing')
    if pending:base['caveat']+=f' {pending} of {len(rows)} sampled messages await completed English processing.'
    if len(rows)>=MAX_ROWS:base['caveat']+=f' Limited to the latest {MAX_ROWS} sampled messages.'
    return base
