-- 영어 화면에서 보여 줄 AI 요약. 예전 요약은 비어 있고, 다음 요약 때 채운다.
ALTER TABLE ai_summaries ADD COLUMN summary_en VARCHAR(800) NULL;
