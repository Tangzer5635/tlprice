-- Virement entre ses propres comptes : deux operations recurrentes liees
-- (debit sur le compte de depart, credit sur le compte d arrivee).
ALTER TABLE operation_recurrente ADD COLUMN virement_partenaire_id BIGINT;
ALTER TABLE operation_recurrente ADD CONSTRAINT fk_operation_virement_partenaire
    FOREIGN KEY (virement_partenaire_id) REFERENCES operation_recurrente (id) ON DELETE SET NULL;
