package com.nanya.gestion.referentiel;

import com.nanya.gestion.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Résout le client ou l'intermédiaire choisi dans un formulaire : soit un id existant, soit un nom
 * tapé à la main. Un nom inconnu crée la fiche à l'enregistrement ; un nom déjà connu (casse ignorée)
 * réutilise la fiche existante, pour éviter les doublons.
 */
@Service
@RequiredArgsConstructor
public class TiersService {

    private final ClientRepository clientRepo;
    private final IntermediaireRepository intermediaireRepo;

    @Transactional
    public Client client(Long id, String nom) {
        if (id != null) {
            return clientRepo.findById(id).orElseThrow(() -> ApiException.notFound("Client"));
        }
        String n = nettoyer(nom);
        if (n == null) return null;
        return clientRepo.findFirstByNomIgnoreCase(n).orElseGet(() -> {
            Client c = new Client();
            c.setNom(n);
            return clientRepo.save(c);
        });
    }

    @Transactional
    public Intermediaire intermediaire(Long id, String nom) {
        if (id != null) {
            return intermediaireRepo.findById(id).orElseThrow(() -> ApiException.notFound("Intermédiaire"));
        }
        String n = nettoyer(nom);
        if (n == null) return null;
        return intermediaireRepo.findFirstByNomIgnoreCase(n).orElseGet(() -> {
            Intermediaire i = new Intermediaire();
            i.setNom(n);
            return intermediaireRepo.save(i);
        });
    }

    private static String nettoyer(String nom) {
        if (nom == null) return null;
        String n = nom.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) return null;
        return n.length() > 150 ? n.substring(0, 150) : n;
    }
}
