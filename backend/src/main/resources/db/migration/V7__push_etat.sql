-- Etat du dernier envoi push par appareil : un abonnement refuse par Apple
-- (cle VAPID changee, abonnement perime) se voit et se repare a l ouverture.
ALTER TABLE abonnement_push ADD COLUMN dernier_envoi timestamp(6) with time zone;
ALTER TABLE abonnement_push ADD COLUMN dernier_statut integer;
