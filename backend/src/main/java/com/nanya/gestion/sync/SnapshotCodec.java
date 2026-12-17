package com.nanya.gestion.sync;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.compta.Ecriture;
import com.nanya.gestion.compta.LigneEcriture;
import com.nanya.gestion.justificatif.Justificatif;
import com.nanya.gestion.justificatif.PieceJointe;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Transient;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transforme un enregistrement en « instantané » portable (une table de valeurs simples) et inversement.
 * Ce qui dépend de la base locale est traduit en identifiants universels :
 * <ul>
 *   <li>une référence à un autre enregistrement (client du voyage, camion…) devient son uuid ;</li>
 *   <li>le reçu joint ({@link PieceJointe}) devient l'uuid du justificatif ;</li>
 *   <li>le document d'origine d'une écriture ou d'un mouvement automatique ({@code source/sourceId})
 *   devient l'uuid de ce document, sinon une modification du document sur un autre poste créerait une
 *   seconde écriture au lieu de mettre à jour la première.</li>
 * </ul>
 * Les montants sont transmis en texte pour ne perdre aucun centime.
 */
@Component
public class SnapshotCodec {

    /** Une référence vers un enregistrement absent de cette base (il arrivera dans un envoi suivant). */
    public static class ReferenceManquante extends RuntimeException {
        public ReferenceManquante(String message) {
            super(message);
        }
    }

    private static final Map<Class<?>, List<Field>> CHAMPS = new ConcurrentHashMap<>();

    /** État propre à chaque base, jamais transmis : le fichier d'un reçu voyage à part (SyncFichiersService). */
    static final java.util.Set<String> LOCAUX_JUSTIFICATIF = java.util.Set.of("contenu", "contenuPresent", "contenuEnvoye");

    private static boolean local(Object o, String champ) {
        return o instanceof Justificatif && LOCAUX_JUSTIFICATIF.contains(champ);
    }

    @PersistenceContext
    private EntityManager em;

    // ------------------------------------------------------------------ lecture

    public Map<String, Object> versInstantane(Object entite) {
        Object e = Hibernate.unproxy(entite);
        Map<String, Object> m = new LinkedHashMap<>();
        for (Field f : champs(e.getClass())) {
            if (f.getName().equals("id") || local(e, f.getName())) {
                continue;
            }
            Object v = lire(f, e);
            if (f.getName().equals("sourceId")) {
                m.put("sourceUuid", sourceUuid(e, (Long) v));
                continue;
            }
            m.put(f.getName(), encoder(f, v));
        }
        return m;
    }

    private Object encoder(Field f, Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Collection<?> c) {
            List<Object> l = new ArrayList<>();
            for (Object x : c) {
                l.add(encoderObjet(x));
            }
            return l;
        }
        return encoderValeur(v);
    }

    private Object encoderObjet(Object x) {
        Object o = Hibernate.unproxy(x);
        Map<String, Object> m = new LinkedHashMap<>();
        for (Field f : champs(o.getClass())) {
            if (f.getName().equals("id") || (o instanceof LigneEcriture && f.getName().equals("ecriture"))) {
                continue;
            }
            m.put(f.getName(), encoderValeur(lire(f, o)));
        }
        return m;
    }

    private Object encoderValeur(Object v) {
        if (v == null) return null;
        if (v instanceof BaseEntity b) return String.valueOf(b.getUuid());
        if (v instanceof PieceJointe p) {
            if (p.getJustificatifId() == null) return null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("justificatif", uuidDe(Justificatif.class, p.getJustificatifId()));
            m.put("nom", p.getJustificatifNom());
            return m;
        }
        if (v instanceof BigDecimal d) return d.toPlainString();
        if (v instanceof Enum<?> en) return en.name();
        if (v instanceof byte[] b) return Base64.getEncoder().encodeToString(b);
        if (v instanceof UUID || v instanceof Instant || v instanceof LocalDate || v instanceof LocalDateTime
                || v instanceof OffsetDateTime) return v.toString();
        return v; // String, Boolean, Integer, Long, Double
    }

    private String sourceUuid(Object e, Long sourceId) {
        if (sourceId == null) return null;
        String source = (String) lire(champ(e.getClass(), "source"), e);
        Class<?> c = source == null ? null : EntitesSync.SOURCES.get(source);
        return c == null ? null : uuidDe(c, sourceId);
    }

    // ------------------------------------------------------------------ écriture

    /** Recopie l'instantané dans {@code cible} (nouvelle ou existante). Les champs absents ne sont pas touchés. */
    public void appliquer(Map<String, Object> m, Object cible) {
        for (Field f : champs(cible.getClass())) {
            String nom = f.getName();
            if (nom.equals("id") || nom.equals("uuid") || local(cible, nom)) {
                continue;
            }
            if (nom.equals("sourceId")) {
                if (m.containsKey("sourceUuid")) {
                    String source = (String) m.get("source");
                    Class<?> c = source == null ? null : EntitesSync.SOURCES.get(source);
                    Object su = m.get("sourceUuid");
                    ecrire(f, cible, su == null || c == null ? null : idDe(c, UUID.fromString((String) su), true));
                }
                continue;
            }
            if (!m.containsKey(nom)) {
                continue;
            }
            Object v = m.get(nom);
            if (Collection.class.isAssignableFrom(f.getType())) {
                remplacerListe(f, cible, v);
            } else {
                ecrire(f, cible, decoder(f.getType(), v));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void remplacerListe(Field f, Object cible, Object v) {
        Collection<Object> liste = (Collection<Object>) lire(f, cible);
        Class<?> type = (Class<?>) ((ParameterizedType) f.getGenericType()).getActualTypeArguments()[0];
        List<Object> nouveaux = new ArrayList<>();
        if (v != null) {
            for (Object x : (List<Object>) v) {
                Object el = nouvelle(type);
                Map<String, Object> mx = (Map<String, Object>) x;
                for (Field fx : champs(type)) {
                    if (fx.getName().equals("id") || !mx.containsKey(fx.getName())) continue;
                    ecrire(fx, el, decoder(fx.getType(), mx.get(fx.getName())));
                }
                nouveaux.add(el);
            }
        }
        liste.clear();
        if (cible instanceof Ecriture e) {
            for (Object l : nouveaux) e.addLigne((LigneEcriture) l);
        } else {
            liste.addAll(nouveaux);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object decoder(Class<?> t, Object v) {
        if (v == null) {
            return t.isPrimitive() ? defautPrimitif(t) : null;
        }
        if (BaseEntity.class.isAssignableFrom(t)) {
            UUID u = UUID.fromString((String) v);
            Object ref = trouver(t, u);
            if (ref == null) {
                throw new ReferenceManquante(t.getSimpleName() + " " + u + " pas encore reçu");
            }
            return ref;
        }
        if (t == PieceJointe.class) {
            Map<String, Object> m = (Map<String, Object>) v;
            Object ju = m.get("justificatif");
            Long id = ju == null ? null : idDe(Justificatif.class, UUID.fromString((String) ju), true);
            return id == null ? null : new PieceJointe(id, (String) m.get("nom"));
        }
        if (t == String.class) return v.toString();
        if (t == BigDecimal.class) return new BigDecimal(v.toString());
        if (t == Long.class || t == long.class) return ((Number) v).longValue();
        if (t == Integer.class || t == int.class) return ((Number) v).intValue();
        if (t == Double.class || t == double.class) return ((Number) v).doubleValue();
        if (t == Boolean.class || t == boolean.class) return v instanceof Boolean b ? b : Boolean.parseBoolean(v.toString());
        if (t == LocalDate.class) return LocalDate.parse(v.toString());
        if (t == Instant.class) return Instant.parse(v.toString());
        if (t == LocalDateTime.class) return LocalDateTime.parse(v.toString());
        if (t == OffsetDateTime.class) return OffsetDateTime.parse(v.toString());
        if (t == UUID.class) return UUID.fromString(v.toString());
        if (t == byte[].class) return Base64.getDecoder().decode(v.toString());
        if (t.isEnum()) return Enum.valueOf((Class<Enum>) t, v.toString());
        throw new IllegalArgumentException("Type non synchronisable : " + t.getName());
    }

    // ------------------------------------------------------------------ recherche par uuid

    public Object trouver(Class<?> type, UUID uuid) {
        List<?> l = em.createQuery("select e from " + type.getSimpleName() + " e where e.uuid = :u")
                .setParameter("u", uuid).getResultList();
        return l.isEmpty() ? null : l.get(0);
    }

    private String uuidDe(Class<?> type, Long id) {
        List<?> l = em.createQuery("select e.uuid from " + type.getSimpleName() + " e where e.id = :id")
                .setParameter("id", id).getResultList();
        return l.isEmpty() ? null : String.valueOf(l.get(0));
    }

    private Long idDe(Class<?> type, UUID uuid, boolean obligatoire) {
        List<?> l = em.createQuery("select e.id from " + type.getSimpleName() + " e where e.uuid = :u")
                .setParameter("u", uuid).getResultList();
        if (l.isEmpty()) {
            if (obligatoire) throw new ReferenceManquante(type.getSimpleName() + " " + uuid + " pas encore reçu");
            return null;
        }
        return (Long) l.get(0);
    }

    // ------------------------------------------------------------------ réflexion

    static List<Field> champs(Class<?> c) {
        return CHAMPS.computeIfAbsent(c, k -> {
            List<Field> l = new ArrayList<>();
            for (Class<?> x = k; x != null && x != Object.class; x = x.getSuperclass()) {
                for (Field f : x.getDeclaredFields()) {
                    int mod = f.getModifiers();
                    if (Modifier.isStatic(mod) || Modifier.isTransient(mod) || f.isAnnotationPresent(Transient.class)
                            || f.isSynthetic()) {
                        continue;
                    }
                    f.setAccessible(true);
                    l.add(f);
                }
            }
            return l;
        });
    }

    private static Field champ(Class<?> c, String nom) {
        return champs(c).stream().filter(f -> f.getName().equals(nom)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(c.getSimpleName() + "." + nom));
    }

    static Object lire(Field f, Object o) {
        try {
            return f.get(o);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static void ecrire(Field f, Object o, Object v) {
        try {
            f.set(o, v);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static Object nouvelle(Class<?> c) {
        try {
            var ctor = c.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Impossible de créer " + c.getName(), e);
        }
    }

    private static Object defautPrimitif(Class<?> t) {
        if (t == boolean.class) return false;
        if (t == int.class) return 0;
        if (t == long.class) return 0L;
        if (t == double.class) return 0d;
        return null;
    }
}
