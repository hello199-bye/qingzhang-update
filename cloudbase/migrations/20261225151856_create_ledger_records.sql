-- 青账账本同步表：每条记录 = 用户 + 数据类型 + 本地记录 id，soft delete 用 deleted=true
CREATE TABLE IF NOT EXISTS public.ledger_records (
  doc_id text PRIMARY KEY,
  user_id text NOT NULL DEFAULT auth.uid(),
  kind text NOT NULL,
  record_id text NOT NULL,
  updated_at bigint NOT NULL,
  deleted boolean NOT NULL DEFAULT false,
  data jsonb NOT NULL DEFAULT '{}'::jsonb,
  CONSTRAINT ledger_records_user_kind_record_key UNIQUE (user_id, kind, record_id)
);

CREATE INDEX IF NOT EXISTS idx_ledger_records_user_updated
  ON public.ledger_records (user_id, updated_at, record_id);

-- 表级权限：只有登录用户（authenticated）可以读写；匿名用户无权限
GRANT SELECT, INSERT, UPDATE, DELETE ON public.ledger_records TO authenticated;

-- 行级安全：每个用户只能读写 user_id 等于自己 JWT sub 的行
ALTER TABLE public.ledger_records ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS ledger_records_select_own ON public.ledger_records;
CREATE POLICY ledger_records_select_own ON public.ledger_records
  FOR SELECT TO authenticated
  USING (user_id = auth.uid());

DROP POLICY IF EXISTS ledger_records_insert_own ON public.ledger_records;
CREATE POLICY ledger_records_insert_own ON public.ledger_records
  FOR INSERT TO authenticated
  WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS ledger_records_update_own ON public.ledger_records;
CREATE POLICY ledger_records_update_own ON public.ledger_records
  FOR UPDATE TO authenticated
  USING (user_id = auth.uid())
  WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS ledger_records_delete_own ON public.ledger_records;
CREATE POLICY ledger_records_delete_own ON public.ledger_records
  FOR DELETE TO authenticated
  USING (user_id = auth.uid());
