package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Historique des conflits (sur le serveur central) : pour chaque enregistrement modifié à deux endroits,
 * la version gardée, la version écartée et les champs qui diffèrent. Rien à valider : la version la plus
 * récente est déjà appliquée partout, l'historique sert seulement à retrouver une saisie écartée.
 */
@Service
@RequiredArgsConstructor
public class ConflitService {

    private static final Set<String> IGNORES = Set.of("uuid", "createdAt", "createdBy", "updatedAt", "updatedBy",
            "derniereConnexion", "passwordHash", "contenu");
    private static final List<String> LIBELLES = List.of("reference", "numero", "nom", "libelle", "username",
            "plaqueTete", "designation", "cle");

    private final JdbcTemplate jdbc;
    private final SyncServeurService serveur;

    public record Difference(String champ, String gardee, String ecartee) {
    }

    public record Conflit(long id, String entite, String libelle, Instant horodatage, String gardeePar,
                          String ecarteeDe, String motif, List<Difference> differences) {
    }

    @Transactional(readOnly = true)
    public List<Conflit> liste(int limite) {
        Map<String, String> noms = new HashMap<>();
        jdbc.query("select poste_uuid, nom, numero from sync_poste_distant", rs -> {
            noms.put(String.valueOf(rs.getObject(1, UUID.class)),
                    "Poste " + rs.getInt(3) + (rs.getString(2) == null ? "" : " (" + rs.getString(2) + ")"));
        });
        return jdbc.query("select id, entite, cle, horodatage, origine_gagnante, origine_perdante, version_gagnante, "
                        + "version_perdante, motif from sync_conflit order by id desc limit ?",
                (rs, i) -> {
                    Map<String, Object> g = serveur.depuisJson(rs.getString(7));
                    Map<String, Object> p = serveur.depuisJson(rs.getString(8));
                    return new Conflit(rs.getLong(1), rs.getString(2), libelle(g, p, rs.getString(3)),
                            rs.getObject(4, OffsetDateTime.class).toInstant(), nom(noms, rs.getString(5)),
                            nom(noms, rs.getString(6)), rs.getString(9), differences(g, p));
                }, limite);
    }

    private static String nom(Map<String, String> noms, String origine) {
        if (origine == null || SyncServeurService.ORIGINE_SERVEUR.equals(origine)) return "En ligne (serveur)";
        return noms.getOrDefault(origine, "Poste inconnu");
    }

    private static String libelle(Map<String, Object> g, Map<String, Object> p, String cle) {
        for (Map<String, Object> m : new Map[]{g, p}) {
            if (m == null) continue;
            for (String k : LIBELLES) {
                Object v = m.get(k);
                if (v != null && !v.toString().isBlank()) {
                    Object prenom = m.get("prenom");
                    return v + (k.equals("nom") && prenom != null ? " " + prenom : "");
                }
            }
        }
        return cle;
    }

    static List<Difference> differences(Map<String, Object> g, Map<String, Object> p) {
        List<Difference> l = new ArrayList<>();
        if (g == null || p == null) {
            l.add(new Difference("(enregistrement)", g == null ? "supprimé" : "conservé", p == null ? "supprimé" : "modifié"));
            return l;
        }
        Set<String> champs = new LinkedHashSet<>(g.keySet());
        champs.addAll(p.keySet());
        for (String c : champs) {
            if (IGNORES.contains(c)) continue;
            String a = texte(g.get(c));
            String b = texte(p.get(c));
            if (!Objects.equals(a, b)) {
                l.add(new Difference(c, a, b));
            }
        }
        return l;
    }

    private static String texte(Object v) {
        if (v == null) return null;
        if (v instanceof List<?> lst) return lst.size() + " ligne(s) : " + lst;
        return v.toString();
    }
}
