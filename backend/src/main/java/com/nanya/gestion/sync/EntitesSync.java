package com.nanya.gestion.sync;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.compta.CompteComptable;
import com.nanya.gestion.compta.Ecriture;
import com.nanya.gestion.compta.sage.ImportSage;
import com.nanya.gestion.justificatif.Justificatif;
import com.nanya.gestion.parametre.Parametre;
import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.Client;
import com.nanya.gestion.referentiel.Intermediaire;
import com.nanya.gestion.rh.AvanceSalaire;
import com.nanya.gestion.rh.BulletinPaie;
import com.nanya.gestion.rh.Conge;
import com.nanya.gestion.rh.Employe;
import com.nanya.gestion.security.AppUser;
import com.nanya.gestion.transport.DepenseCamion;
import com.nanya.gestion.transport.Incident;
import com.nanya.gestion.transport.Voyage;
import com.nanya.gestion.tresorerie.MouvementTresorerie;
import com.nanya.gestion.vente.BonChargement;
import com.nanya.gestion.vente.BonCommande;
import com.nanya.gestion.vente.BonEnlevement;
import com.nanya.gestion.vente.PrixStandard;
import com.nanya.gestion.vente.Versement;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.entity.AbstractEntityPersister;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Entités synchronisées, dans l'ordre où l'on peut les créer (une entité ne dépend que de celles d'avant).
 */
@Component
public class EntitesSync {

    /** Ordre de dépendance : utilisé pour l'envoi initial de toutes les données d'un poste. */
    public static final List<Class<?>> ORDRE = List.of(
            AppUser.class, Parametre.class, CompteComptable.class,
            Camion.class, Client.class, Intermediaire.class, Employe.class, Justificatif.class,
            Conge.class, AvanceSalaire.class, BulletinPaie.class,
            Versement.class, BonCommande.class, BonEnlevement.class, BonChargement.class, PrixStandard.class,
            Voyage.class, Incident.class, DepenseCamion.class,
            MouvementTresorerie.class, ImportSage.class, Ecriture.class);

    /**
     * Données de référence identifiées par un numéro métier : deux bases qui ont créé chacune « le compte 571 »
     * ou « l'utilisateur admin » parlent du même enregistrement, il est fusionné au lieu d'être dupliqué.
     */
    public static final Map<Class<?>, String> CLE_NATURELLE = Map.of(
            AppUser.class, "username",
            CompteComptable.class, "numero",
            Camion.class, "plaqueTete");

    /** Écritures et mouvements de trésorerie automatiques : code source -> document d'origine. */
    public static final Map<String, Class<?>> SOURCES = Map.ofEntries(
            Map.entry("SAGE", ImportSage.class),
            Map.entry("AVANCE", AvanceSalaire.class),
            Map.entry("PAIE", BulletinPaie.class),
            Map.entry("PAIEMENT_SALAIRE", BulletinPaie.class),
            Map.entry("VOYAGE", Voyage.class),
            Map.entry("INCIDENT", Incident.class),
            Map.entry("DEPENSE_CAMION", DepenseCamion.class),
            Map.entry("TRESORERIE", MouvementTresorerie.class),
            Map.entry("VERSEMENT", Versement.class),
            Map.entry("COMMANDE", BonCommande.class),
            Map.entry("ENLEVEMENT", BonEnlevement.class));

    private final Map<String, Class<?>> parNom = new LinkedHashMap<>();
    private final Map<Class<?>, String> tables = new LinkedHashMap<>();

    public EntitesSync(EntityManagerFactory emf) {
        SessionFactoryImplementor sf = emf.unwrap(SessionFactoryImplementor.class);
        for (Class<?> c : ORDRE) {
            parNom.put(c.getSimpleName(), c);
            AbstractEntityPersister p = (AbstractEntityPersister) sf.getMappingMetamodel().getEntityDescriptor(c);
            tables.put(c, p.getTableName());
        }
    }

    public Class<?> classe(String nom) {
        Class<?> c = parNom.get(nom);
        if (c == null) {
            throw new IllegalArgumentException("Entité non synchronisée : " + nom);
        }
        return c;
    }

    public boolean connue(String nom) {
        return parNom.containsKey(nom);
    }

    public String table(Class<?> c) {
        return tables.get(c);
    }

    public static boolean estDocument(Class<?> c) {
        return BaseEntity.class.isAssignableFrom(c);
    }
}
