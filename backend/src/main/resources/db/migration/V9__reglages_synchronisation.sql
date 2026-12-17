-- v1.5.0
-- Réglages de connexion au serveur central, modifiables dans l'application par l'administrateur
-- (Administration > Synchronisation) sans redémarrer.
alter table poste_local add column role varchar(12);
alter table poste_local add column cle_sync varchar(200);
