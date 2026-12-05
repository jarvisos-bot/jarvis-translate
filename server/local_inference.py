"""Optional offline Spanish-English text route; pinned models provisioned separately.
No network access, account credentials, or cloud inference.
"""
from pathlib import Path
import time

class LocalTranslation:
    def __init__(self, model_path, threads=2, min_confidence=.8):
        self.path=Path(model_path).resolve(strict=True)
        if not 1<=threads<=4:raise ValueError('Invalid thread limit')
        self.threads=threads;self.min_confidence=min_confidence
        self.engine=None;self.detector=None;self.load_seconds=0.0;self.calls=[]
    def identify(self,text):
        if self.detector is None:
            from py3langid.langid import LanguageIdentifier, MODEL_FILE
            self.detector=LanguageIdentifier.from_pickled_model(MODEL_FILE,norm_probs=True)
        lang,confidence=self.detector.classify(text)
        if lang not in ('es','en') or confidence<self.min_confidence:raise ValueError('Uncertain or unsupported message language')
        return lang
    def _load(self):
        if self.engine is not None:return
        import ctranslate2,sentencepiece as spm
        t=time.monotonic();self.source=spm.SentencePieceProcessor(model_file=str(self.path/'source.spm'));self.target=spm.SentencePieceProcessor(model_file=str(self.path/'target.spm'))
        self.engine=ctranslate2.Translator(str(self.path),device='cpu',compute_type='int8',intra_threads=self.threads,inter_threads=1);self.load_seconds=time.monotonic()-t
    def translate(self,text,language=None):
        if not isinstance(text,str) or not text.strip() or len(text)>12000:raise ValueError('Empty or oversized text')
        t=time.monotonic();lang=language or self.identify(text)
        if lang=='en':return 'en',text
        if lang!='es':raise ValueError('Unsupported transcript language')
        self._load()
        # Limit token length rather than silently truncating a message.
        tokens=self.source.encode(text,out_type=str)+['</s>']
        if len(tokens)>512:raise ValueError('Text exceeds local translation token budget')
        result=self.engine.translate_batch([tokens],beam_size=2,max_input_length=512,max_decoding_length=512)[0].hypotheses[0]
        if '</s>' in result:result=result[:result.index('</s>')]
        if len(result)>=512:raise ValueError('Translation output reached length limit')
        english=self.target.decode(result).strip()
        if not english:raise ValueError('No translated text')
        self.calls.append({'task':'text_translation','seconds':round(time.monotonic()-t,3)})
        return lang,english
