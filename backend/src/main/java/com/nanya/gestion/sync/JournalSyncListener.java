package com.nanya.gestion.sync;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.compta.LigneEcriture;
import com.nanya.gestion.parametre.Parametre;
import org.hibernate.Hibernate;
import org.hibernate.action.spi.AfterTransactionCompletionProcess;
import org.hibernate.action.spi.BeforeTransactionCompletionProcess;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.event.spi.EventSource;
import org.hibernate.event.spi.PostCollectionRecreateEvent;
import org.hibernate.event.spi.PostCollectionRecreateEventListener;
import org.hibernate.event.spi.PostCollectionRemoveEvent;
import org.hibernate.event.spi.PostCollectionRemoveEventListener;
import org.hibernate.event.spi.PostCollectionUpdateEvent;
import org.hibernate.event.spi.PostCollectionUpdateEventListener;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostDeleteEventListener;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Note chaque création (I), modification (U) et suppression (D) dans {@code journal_sync}, dans la même
 * transaction que le changement : si la transaction échoue, rien n'est noté ; si elle réussit, le
 * changement est forcément noté. Les lignes d'écriture et les listes d'un voyage (recettes, charges) sont
 * notées comme une modification du document qui les porte, car elles voyagent avec lui.
 *
 * <p>Dans une même transaction, les opérations sur un même enregistrement sont résumées : créé puis
 * modifié = créé ; modifié puis supprimé = supprimé ; créé puis supprimé = rien.</p>
 */
public class JournalSyncListener implements PostInsertEventListener, PostUpdateEventListener,
        PostDeleteEventListener, PostCollectionRecreateEventListener, PostCollectionUpdateEventListener,
        PostCollectionRemoveEventListener {

    private static final String INSERT = "insert into journal_sync (entite, cle, operation, horodatage, transmis, origine, "
            + "date_modif) values (?, ?, ?, ?, false, ?, ?)";

    /** Opérations en attente, par session Hibernate du fil courant. */
    private static final ThreadLocal<Map<SharedSessionContractImplementor, Map<String, String[]>>> EN_COURS =
            ThreadLocal.withInitial(IdentityHashMap::new);

    @Override
    public void onPostInsert(PostInsertEvent event) {
        noter(event.getSession(), event.getEntity(), "I");
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        noter(event.getSession(), event.getEntity(), "U");
    }

    @Override
    public void onPostDelete(PostDeleteEvent event) {
        noter(event.getSession(), event.getEntity(), "D");
    }

    @Override
    public void onPostRecreateCollection(PostCollectionRecreateEvent event) {
        noterProprietaire(event.getSession(), event.getAffectedOwnerOrNull());
    }

    @Override
    public void onPostUpdateCollection(PostCollectionUpdateEvent event) {
        noterProprietaire(event.getSession(), event.getAffectedOwnerOrNull());
    }

    @Override
    public void onPostRemoveCollection(PostCollectionRemoveEvent event) {
        noterProprietaire(event.getSession(), event.getAffectedOwnerOrNull());
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    private void noterProprietaire(EventSource session, Object proprietaire) {
        if (proprietaire != null) {
            noter(session, proprietaire, "U");
        }
    }

    private void noter(EventSource session, Object entite, String operation) {
        if (!SyncContext.journalActif()) {
            return;
        }
        // Une ligne d'écriture voyage avec son écriture.
        if (entite instanceof LigneEcriture l) {
            if (l.getEcriture() == null) {
                return;
            }
            entite = l.getEcriture();
            operation = "U";
        }
        String nom;
        String cle;
        if (entite instanceof BaseEntity b) {
            if (b.getUuid() == null) {
                return;
            }
            nom = Hibernate.getClass(entite).getSimpleName();
            cle = b.getUuid().toString();
        } else if (entite instanceof Parametre p) {
            nom = "Parametre";
            cle = p.getCle();
        } else {
            return;
        }

        Map<SharedSessionContractImplementor, Map<String, String[]>> parSession = EN_COURS.get();
        Map<String, String[]> ops = parSession.get(session);
        if (ops == null) {
            ops = new LinkedHashMap<>();
            parSession.put(session, ops);
            enregistrerEcriture(session);
        }
        String k = nom + "|" + cle;
        String[] avant = ops.get(k);
        String op = resumer(avant == null ? null : avant[2], operation);
        if (op == null) {
            ops.remove(k);
        } else {
            Instant d = SyncContext.dateModif();
            ops.put(k, new String[]{nom, cle, op, SyncContext.origine(), d == null ? null : d.toString()});
        }
    }

    /** Résume deux opérations successives sur le même enregistrement ; null = plus rien à transmettre. */
    static String resumer(String avant, String apres) {
        if (avant == null) return apres;
        if ("I".equals(avant)) return "D".equals(apres) ? null : "I";
        if ("D".equals(avant)) return "I".equals(apres) ? "U" : "D";
        return "D".equals(apres) ? "D" : "U";
    }

    private void enregistrerEcriture(EventSource session) {
        session.getActionQueue().registerProcess((BeforeTransactionCompletionProcess) s -> {
            Map<String, String[]> ops = EN_COURS.get().remove(s);
            if (ops == null || ops.isEmpty()) {
                return;
            }
            Timestamp maintenant = Timestamp.from(Instant.now());
            s.doWork(cx -> {
                try (PreparedStatement ps = cx.prepareStatement(INSERT)) {
                    for (String[] op : ops.values()) {
                        ps.setString(1, op[0]);
                        ps.setString(2, op[1]);
                        ps.setString(3, op[2]);
                        ps.setTimestamp(4, maintenant);
                        ps.setString(5, op[3]);
                        ps.setTimestamp(6, op[4] == null ? maintenant : Timestamp.from(Instant.parse(op[4])));
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            });
        });
        // Transaction annulée : on oublie ce qui avait été noté.
        session.getActionQueue().registerProcess((AfterTransactionCompletionProcess) (succes, s) -> {
            EN_COURS.get().remove(s);
            if (EN_COURS.get().isEmpty()) {
                EN_COURS.remove();
            }
        });
    }
}
