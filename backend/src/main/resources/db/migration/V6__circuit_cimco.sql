-- v1.4.0
-- Circuit de vente aligné sur les documents CIMCO :
--   bon de commande NANYA -> bon d'enlèvement CIMCO (rappelle le n° du bon de commande)
--                         -> bon de chargement CIMCO (rappelle le n° du bon d'enlèvement, « Trans. Contact »).
-- Auparavant l'enlèvement dépendait du chargement : le lien est inversé.

-- 1. Bon d'enlèvement : rattaché directement au bon de commande, avec les champs du bon CIMCO.
alter table bon_enlevement add column commande_id bigint;
alter table bon_enlevement add column designation varchar(150);
alter table bon_enlevement add column destination varchar(150);
alter table bon_enlevement add column lieu_chargement varchar(150);

update bon_enlevement set
    commande_id = (select c.commande_id from bon_chargement c where c.id = bon_enlevement.chargement_id),
    destination = (select c.destination from bon_chargement c where c.id = bon_enlevement.chargement_id),
    lieu_chargement = (select c.lieu_chargement from bon_chargement c where c.id = bon_enlevement.chargement_id);

alter table bon_enlevement alter column commande_id set not null;

-- 2. Bon de chargement : rattaché au bon d'enlèvement ; tonnage chargé et transport portés par le chargement.
alter table bon_chargement add column enlevement_id bigint;
alter table bon_chargement add column quantite numeric(14,3);
alter table bon_chargement add column montant_transport numeric(18,2);
alter table bon_chargement add column chauffeur_contact varchar(40);
alter table bon_chargement add column numero_pesee varchar(60);
alter table bon_chargement add column date_expiration date;

update bon_chargement set
    enlevement_id = (select min(e.id) from bon_enlevement e where e.chargement_id = bon_chargement.id),
    quantite = (select coalesce(sum(e.quantite), 0) from bon_enlevement e where e.chargement_id = bon_chargement.id),
    montant_transport = (select coalesce(sum(e.montant_transport), 0) from bon_enlevement e
                         where e.chargement_id = bon_chargement.id);

-- Un chargement sans enlèvement n'a plus de sens dans le nouveau circuit (aucun en production au moment
-- de la migration).
delete from bon_chargement where enlevement_id is null;

alter table bon_chargement alter column enlevement_id set not null;
alter table bon_chargement alter column quantite set not null;

-- 3. Anciens liens supprimés, nouveaux liens posés.
alter table bon_enlevement drop constraint if exists fkmsh2xhfyn4ea2lugmvjm7lvpx;
alter table bon_enlevement drop column chargement_id;
alter table bon_enlevement drop column montant_transport;
alter table bon_chargement drop constraint if exists fkk2f3xnx7hne4mjo2w8yyed031;
alter table bon_chargement drop column commande_id;

alter table bon_enlevement add constraint fk_enlevement_commande foreign key (commande_id) references bon_commande;
alter table bon_chargement add constraint fk_chargement_enlevement foreign key (enlevement_id) references bon_enlevement;

create index idx_enlevement_commande on bon_enlevement (commande_id);
create index idx_chargement_enlevement on bon_chargement (enlevement_id);
