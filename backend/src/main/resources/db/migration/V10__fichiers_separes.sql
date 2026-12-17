-- v1.5.0
-- Mode hybride : le fichier d'un reçu voyage à part des données, en petits envois.
--   contenu_present : le fichier est bien dans cette base (sinon il est en cours de téléchargement)
--   contenu_envoye  : sur un poste, le fichier a été envoyé au serveur central
alter table justificatif add column contenu_present boolean default true not null;
alter table justificatif add column contenu_envoye boolean default false not null;
alter table justificatif alter column contenu drop not null;
