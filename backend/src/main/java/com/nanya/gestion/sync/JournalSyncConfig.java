package com.nanya.gestion.sync;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.springframework.context.annotation.Configuration;

/** Branche le journal des changements sur Hibernate. */
@Configuration
@RequiredArgsConstructor
public class JournalSyncConfig {

    private final EntityManagerFactory emf;

    @PostConstruct
    void brancher() {
        EventListenerRegistry registre = emf.unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry().getService(EventListenerRegistry.class);
        JournalSyncListener l = new JournalSyncListener();
        registre.appendListeners(EventType.POST_INSERT, l);
        registre.appendListeners(EventType.POST_UPDATE, l);
        registre.appendListeners(EventType.POST_DELETE, l);
        registre.appendListeners(EventType.POST_COLLECTION_RECREATE, l);
        registre.appendListeners(EventType.POST_COLLECTION_UPDATE, l);
        registre.appendListeners(EventType.POST_COLLECTION_REMOVE, l);
    }
}
