-- Multi-comptes : plusieurs banques (connexions) et plusieurs comptes par
-- utilisateur. Le compte existant devient « Compte courant », principal, et
-- tout ce qui existait (operations, depenses, lignes bancaires, historique)
-- lui est rattache.

-- 0. Les contraintes « un seul par utilisateur » generees par Hibernate
--    portent des noms aleatoires : on les retrouve par leur table.
DO $$
DECLARE c record;
BEGIN
    FOR c IN
        SELECT con.conname, rel.relname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        WHERE con.contype = 'u' AND rel.relname IN ('compte', 'connexion_bancaire', 'historique_solde')
    LOOP
        EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', c.relname, c.conname);
    END LOOP;
END $$;

-- 1. Connexions : une par banque.
ALTER TABLE connexion_bancaire ADD COLUMN nom_banque varchar(255);
ALTER TABLE connexion_bancaire ADD COLUMN pays_banque varchar(10);
ALTER TABLE connexion_bancaire ALTER COLUMN account_uid DROP NOT NULL;
UPDATE connexion_bancaire cx SET
    nom_banque  = (SELECT cb.nom_banque  FROM config_bancaire cb WHERE cb.utilisateur_id = cx.utilisateur_id),
    pays_banque = (SELECT cb.pays_banque FROM config_bancaire cb WHERE cb.utilisateur_id = cx.utilisateur_id);

-- 2. Comptes : nom, type, banque, identifiant bancaire, compte principal.
ALTER TABLE compte ADD COLUMN nom          varchar(120);
ALTER TABLE compte ADD COLUMN type         varchar(20);
ALTER TABLE compte ADD COLUMN banque       varchar(255);
ALTER TABLE compte ADD COLUMN uid_bancaire varchar(255);
ALTER TABLE compte ADD COLUMN iban_masque  varchar(40);
ALTER TABLE compte ADD COLUMN connexion_id bigint REFERENCES connexion_bancaire (id) ON DELETE SET NULL;
ALTER TABLE compte ADD COLUMN principal    boolean NOT NULL DEFAULT false;
ALTER TABLE compte ADD COLUMN ordre        integer NOT NULL DEFAULT 0;
ALTER TABLE compte ADD COLUMN actif        boolean NOT NULL DEFAULT true;
ALTER TABLE compte ADD COLUMN mots_carte   varchar(255);
UPDATE compte c SET
    nom          = 'Compte courant',
    type         = 'COURANT',
    principal    = true,
    banque       = (SELECT cx.nom_banque  FROM connexion_bancaire cx WHERE cx.utilisateur_id = c.utilisateur_id LIMIT 1),
    connexion_id = (SELECT cx.id          FROM connexion_bancaire cx WHERE cx.utilisateur_id = c.utilisateur_id LIMIT 1),
    uid_bancaire = (SELECT cx.account_uid FROM connexion_bancaire cx WHERE cx.utilisateur_id = c.utilisateur_id LIMIT 1);
ALTER TABLE compte ALTER COLUMN nom SET NOT NULL;
ALTER TABLE compte ALTER COLUMN type SET NOT NULL;
CREATE INDEX compte_utilisateur ON compte (utilisateur_id);

-- 3. Rattachement de l existant au compte principal de chaque utilisateur.
ALTER TABLE operation_recurrente   ADD COLUMN compte_id bigint REFERENCES compte (id) ON DELETE SET NULL;
ALTER TABLE transaction_ponctuelle ADD COLUMN compte_id bigint REFERENCES compte (id) ON DELETE SET NULL;
ALTER TABLE ligne_bancaire         ADD COLUMN compte_id bigint REFERENCES compte (id) ON DELETE CASCADE;
ALTER TABLE historique_solde       ADD COLUMN compte_id bigint REFERENCES compte (id) ON DELETE CASCADE;

UPDATE operation_recurrente o SET compte_id =
    (SELECT c.id FROM compte c WHERE c.utilisateur_id = o.utilisateur_id AND c.principal LIMIT 1);
UPDATE transaction_ponctuelle t SET compte_id =
    (SELECT c.id FROM compte c WHERE c.utilisateur_id = t.utilisateur_id AND c.principal LIMIT 1);
UPDATE ligne_bancaire l SET compte_id =
    (SELECT c.id FROM compte c WHERE c.utilisateur_id = l.utilisateur_id AND c.principal LIMIT 1);
UPDATE historique_solde h SET compte_id =
    (SELECT c.id FROM compte c WHERE c.utilisateur_id = h.utilisateur_id AND c.principal LIMIT 1);

-- Une ligne bancaire et un point d historique appartiennent toujours a un compte.
DELETE FROM ligne_bancaire   WHERE compte_id IS NULL;
DELETE FROM historique_solde WHERE compte_id IS NULL;
ALTER TABLE ligne_bancaire   ALTER COLUMN compte_id SET NOT NULL;
ALTER TABLE historique_solde ALTER COLUMN compte_id SET NOT NULL;

-- 4. Unicite par compte, et non plus par utilisateur.
ALTER TABLE ligne_bancaire DROP CONSTRAINT IF EXISTS ligne_bancaire_reference_unique;
ALTER TABLE ligne_bancaire ADD CONSTRAINT ligne_bancaire_compte_reference UNIQUE (compte_id, reference);
ALTER TABLE historique_solde ADD CONSTRAINT historique_solde_compte_date UNIQUE (compte_id, date_point);
