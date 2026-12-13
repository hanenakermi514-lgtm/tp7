package org.example.historiqueservice.client;

import com.exemple.calcul.grpc.CalculGrpc;
import com.exemple.calcul.grpc.CalculReponse;
import com.exemple.calcul.grpc.CalculRequest;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.PreDestroy;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// Client gRPC de calcul-service : trouve les instances dans l'annuaire Eureka,
// les sollicite a tour de role et reutilise un canal HTTP/2 par instance.
@Service
public class CalculGrpcClient {

    private static final String SERVICE = "calcul-service"; // nom dans l'annuaire

    private final DiscoveryClient discoveryClient;

    // Un canal par adresse "hote:port", cree a la premiere utilisation puis reutilise
    private final Map<String, ManagedChannel> canaux = new ConcurrentHashMap<>();

    // Compteur du tour de role (round robin)
    private final AtomicInteger compteur = new AtomicInteger();

    public CalculGrpcClient(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    // Cree un canal en texte clair (le serveur gRPC du TP n'a pas de TLS)
    private ManagedChannel creerCanal(String adresse) {
        System.out.println("[historique-service] nouveau canal gRPC vers " + adresse);
        return ManagedChannelBuilder.forTarget(adresse)
                .usePlaintext()
                .build();
    }

    // Demande le calcul a UNE instance de calcul-service, en gRPC.
    // Si l'instance est UNAVAILABLE, essaie l'instance suivante.
    // Leve StatusRuntimeException (erreur gRPC) ou IllegalStateException (aucune instance).
    public CalculReponse calculer(String operateur, int a, int b) {
        // 1. Les instances connues de l'annuaire
        List<ServiceInstance> instances = discoveryClient.getInstances(SERVICE);
        if (instances.isEmpty()) {
            throw new IllegalStateException("Aucune instance de " + SERVICE + " dans l'annuaire");
        }

        CalculRequest requete = CalculRequest.newBuilder()
                .setOperateur(operateur).setA(a).setB(b).build();

        StatusRuntimeException derniereErreur = null;

        // 2. Tour de role, avec reessai sur les autres instances si UNAVAILABLE
        int depart = Math.floorMod(compteur.getAndIncrement(), instances.size());
        for (int essai = 0; essai < instances.size(); essai++) {
            ServiceInstance instance = instances.get((depart + essai) % instances.size());

            // 3. Le port gRPC vient des metadonnees publiees par calcul-service
            String portGrpc = instance.getMetadata().getOrDefault("grpc.port", "9090");
            String adresse = instance.getHost() + ":" + portGrpc;

            // 4. Le canal vers cette instance (cree une seule fois par adresse)
            ManagedChannel canal = canaux.computeIfAbsent(adresse, this::creerCanal);

            System.out.println("[historique-service] gRPC -> " + adresse + " : " + operateur);
            try {
                // 5. Le stub bloquant, avec un delai maximum de 3 s
                return CalculGrpc.newBlockingStub(canal)
                        .withDeadlineAfter(3, TimeUnit.SECONDS)
                        .calculer(requete);
            } catch (StatusRuntimeException e) {
                System.err.println("[historique-service] ECHEC vers " + adresse);
                System.err.println("  statut      = " + e.getStatus().getCode());
                System.err.println("  description = " + e.getStatus().getDescription());
                System.err.println("  cause       = " + e.getStatus().getCause());
                if (e.getStatus().getCode() != Status.Code.UNAVAILABLE) {
                    throw e; // erreur metier (INVALID_ARGUMENT...) : inutile de reessayer
                }
                derniereErreur = e; // instance injoignable : on tente la suivante
            }
        }
        throw derniereErreur;
    }

    // Fermeture propre des canaux a l'arret de l'application
    @PreDestroy
    public void fermer() {
        canaux.values().forEach(ManagedChannel::shutdown);
    }
}