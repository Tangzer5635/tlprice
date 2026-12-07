-- Operations « en cours » de la banque (autorisations carte pas encore comptabilisees).
ALTER TABLE transaction_ponctuelle ADD COLUMN reference_banque VARCHAR(200);
CREATE INDEX idx_transaction_reference_banque ON transaction_ponctuelle (utilisateur_id, reference_banque);
-- true si le solde fourni par la banque compte deja les operations en cours.
ALTER TABLE compte ADD COLUMN solde_inclut_en_cours BOOLEAN NOT NULL DEFAULT FALSE;
