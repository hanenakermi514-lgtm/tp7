# TP7 Spring AI : Microservices « Calculatrice » agentiques avec MCP et Groq

**Faculté des Sciences de Sfax – Département d'informatique et des Communications**
**Matière :** Architecture MicroServices – **Filière :** MPSRCC1 – **Année :** 2026-2027
**Enseignantes :** Corinne Amel ZAYANI, Amal ABID
**Étudiante :** Amal ABID *(à adapter)*

---

## 1. Objectif du TP

Ce TP prolonge le TP6 (Spring Cloud + gRPC). Les microservices existants restent les mêmes, mais ils deviennent utilisables par un **agent IA** : l'utilisateur écrit en français (« combien font 8 plus 2 ? », « enregistre ce calcul dans l'historique ») et c'est un **LLM** qui choisit quel microservice appeler, avec quels paramètres, puis qui rédige la réponse.

Pour cela :
- `calcul-service` et `historique-service` deviennent des **serveurs MCP** (Model Context Protocol) : leurs méthodes métier sont publiées comme **outils** (`@McpTool`) sur `POST /mcp`, sans modifier leur API REST ni gRPC ;
- un nouveau microservice **`assistant-service`** (Spring AI) est le **client MCP** : il parle au LLM `openai/gpt-oss-120b` exécuté par **Groq** (API compatible OpenAI), garde une **mémoire de conversation** et expose une API REST (`GET /chat`, `GET /outils`) documentée par Swagger UI.

| Aspect | TP6 | TP7 |
|---|---|---|
| Client | Humain (Swagger UI, Postman) | Agent IA : le LLM choisit l'outil et les paramètres |
| Programmes | 6 | 7 (+ `assistant-service`) |
| Rendre une méthode appelable | `@GetMapping` / gRPC | `@McpTool` sur une classe `...Tools` |
| Découverte | Eureka (instances) | `tools/list` MCP (outils) au démarrage de l'agent |
| Décideur de l'appel | Le programmeur | Le LLM, d'après les descriptions des outils |
| Mémoire | Aucune | `ChatMemory` par `conversationId` |
| Dépendance externe | Aucune | Groq : Internet, clé d'API, quotas |

---

## 2. Architecture réalisée

| Programme | Port | Rôle |
|---|---|---|
| eureka-service | 8761 | Annuaire |
| config-service | 9999 | Serveur de configuration (dépôt Git `calculatrice-config-repo`) |
| gateway-service | 8888 | Passerelle (routes dynamiques) |
| calcul-service (instance 1 / 2) | 8081 / 8083 | REST + gRPC (9091 / 9093) + **serveur MCP** (`/mcp`) |
| historique-service | 8082 | REST + client gRPC + **serveur MCP** (`/mcp`) |
| **assistant-service** | **8090** | **Agent IA** : client MCP + Groq + `GET /chat` |

**Chemin de la question « Enregistre dans l'historique la somme de 8 et 2 » :**

1. Swagger UI → `GET /chat?question=...` sur `assistant-service` (directement sur 8090, ou via la passerelle 8888).
2. `CalculatriceAgent` envoie à Groq : prompt système + mémoire de la conversation + question + liste des 7 outils.
3. Groq ne répond pas en texte : il **demande l'appel de l'outil** `enregistrerOperation {"operateur":"somme","a":8,"b":2}`.
4. Le client MCP envoie `tools/call` à `historique-service` (`POST :8082/mcp`) ; l'outil demande le résultat à `calcul-service` **en gRPC** (`CalculGrpcClient`, TP6, instance trouvée dans Eureka) et enregistre l'opération.
5. Spring AI renvoie le résultat de l'outil à Groq, qui rédige la réponse finale en français.

L'agent ne contient **aucune logique métier** : il ne calcule pas et ne stocke rien.

---

## 3. Travail réalisé

### Partie A : vocabulaire

LLM, prompt système, *tool calling*, agent, MCP (JSON-RPC sur Streamable HTTP), Spring AI (`ChatClient`, `ChatMemory`, advisors), Groq/GroqCloud (LPU, API compatible OpenAI). Voir les réponses aux questions de conception plus bas.

### Partie B : `calcul-service` devient un serveur MCP

- Ajout dans le `pom.xml` : propriété `spring-ai.version`, dépendance `spring-ai-starter-mcp-server-webmvc`, BOM `spring-ai-bom`.
- Classe **`CalculTools`** (`@Component`) avec quatre méthodes `@McpTool` : `somme`, `soustraction`, `produit`, `division`. Elles délèguent à `Calculatrice` (même logique métier que REST et gRPC) et appliquent la limite `calcul.max-operande` relue dans l'`Environment` à chaque appel. La division par zéro est transformée en exception au message clair, lisible par le LLM.
- Dépôt de configuration (`calcul-service.properties`) : `spring.ai.mcp.server.name=calcul-mcp-server`, `protocol=STREAMABLE`, `type=SYNC`, `annotation-scanner.enabled=true`.

**L'API REST est intacte** : `GET /calcul/somme?a=5&b=2` sur l'instance 8081 répond `7`.

<img width="1387" height="977" alt="Capture d&#39;écran 2026-12-05 112342" src="https://github.com/user-attachments/assets/474d0b9a-38b3-4547-9772-d37648faeadc" />


### Partie C : `historique-service` devient un serveur MCP

- Mêmes ajouts Maven qu'en B.
- Classe **`HistoriqueTools`** avec trois outils : `enregistrerOperation` (vérifie l'opérateur, calcule par gRPC via `CalculGrpcClient`, enregistre dans `OperationService`), `listerOperations`, `lireOperation`. Chaque outil retourne une phrase destinée au LLM (résultat ou message d'erreur).
- Dépôt de configuration (`historique-service.properties`) : `spring.ai.mcp.server.*` (nom `historique-mcp-server`).

Vérification : l'API REST de `historique-service` répond toujours comme au TP6 (`POST /operations` → 201).

<img width="1740" height="962" alt="Capture d&#39;écran 2026-12-05 113811" src="https://github.com/user-attachments/assets/05dac901-ee97-4363-9346-f7c10307dbce" />

### Partie D : l'agent `assistant-service`

**D.1 – Clé d'API Groq.** Création d'un compte sur console.groq.com et d'une clé d'API (nom `tp7-calculatrice`) ; modèle utilisé : `openai/gpt-oss-120b`. La clé est lue dans la variable d'environnement `GROQ_API_KEY` et **n'est jamais écrite** dans le projet ni dans le dépôt Git.

<img width="1817" height="1005" alt="Capture d&#39;écran 2026-12-05 114010" src="https://github.com/user-attachments/assets/865f0009-8706-41b0-a207-a7e036e731bf" />


> ⚠️ **Ne pas publier la capture `Capture_d_écran_2026-12-05_114144.png`** (page « Here's your API key ») : la clé y apparaît en clair. Si tu veux la montrer, **floute la clé** avant ; sinon laisse-la de côté. Une clé visible dans un dépôt = « non rendu » d'après le sujet.

**D.2 à D.6 – Le module `assistant-service`.**
- Dépendances : Spring Web, Eureka client, Config client, Actuator, `spring-ai-starter-model-openai` (client OpenAI redirigé vers Groq), `spring-ai-starter-mcp-client`, springdoc. Ni OpenFeign, ni gRPC.
- `application.properties` local : nom, port 8090, `spring.config.import` vers config-service, adresse Eureka, `spring.ai.openai.api-key=${GROQ_API_KEY}`, Actuator.
- `assistant-service.properties` du dépôt : `spring.ai.openai.base-url=https://api.groq.com/openai/v1`, `spring.ai.openai.chat.model=openai/gpt-oss-120b`, `temperature=0.2`, URL des deux serveurs MCP (`calcul` → `http://localhost:8081`, `historique` → `http://localhost:8082`), `type=SYNC`, `toolcallback.enabled=true`.
- **`CalculatriceAgent`** : `ChatClient` avec prompt système (« tu ne calcules jamais toi-même… », « JE NE SAIS PAS » hors sujet), `MessageChatMemoryAdvisor` et `defaultToolCallbacks(outils)`.
- **`AssistantController`** : `GET /chat?question=...&conversation=...` et `GET /outils`.

Vérification dans config-service : deux sources de propriétés, `assistant-service.properties` puis `application.properties` (réglages Eureka communs, `calculatrice.equipe`).

<img width="1915" height="636" alt="Capture d&#39;écran 2026-12-05 120143" src="https://github.com/user-attachments/assets/eb29a611-fe50-4514-9dc7-e7ba18f3b7de" />


**D.7 – Lancement.** `ASSISTANT-SERVICE` s'inscrit dans Eureka (UP, port 8090) à côté de `CALCUL-SERVICE` (2 instances : 8081 et 8083), `CONFIG-SERVICE`, `GATEWAY-SERVICE` et `HISTORIQUE-SERVICE`.
<img width="1906" height="928" alt="Capture d&#39;écran 2026-12-05 123236" src="https://github.com/user-attachments/assets/399d8c09-b499-4ea9-aa23-702be9702a5a" />


<img width="1842" height="992" alt="Capture d&#39;écran 2026-12-05 123324" src="https://github.com/user-attachments/assets/b756c87f-2889-4093-a3df-9f119f45f766" />


`GET /outils` sur le Swagger de l'agent renvoie les **sept outils** découverts au démarrage sur les deux serveurs MCP : `division`, `produit`, `somme`, `soustraction`, `enregistrerOperation`, `lireOperation`, `listerOperations`. Les parties B et C sont donc validées.

<img width="1870" height="958" alt="Capture d&#39;écran 2026-12-05 124249" src="https://github.com/user-attachments/assets/adcc2c9b-85f4-4766-987e-437733e4c662" />


**D.8 – Dialogues avec l'agent** (Swagger UI d'assistant-service, conversation `tp7`) :

| N° | Question | Réponse obtenue | Commentaire |
|---|---|---|---|
| 1 | « Bonjour, que sais-tu faire ? » | *(capture à ajouter)* | aucun outil appelé |
| 2 | « Combien font 8 plus 2 ? » | `10` | outil `somme` → calcul-service |
| 3 | « Multiplie 6 par 7 » | `42` | outil `produit` |
| 4 | « Divise 7 par 0 » | « Erreur : division par zéro impossible. » | message d'erreur de l'outil expliqué par le LLM |
| 5 | « Enregistre dans l'historique la somme de 8 et 2 » | « Operation n°1 enregistrée : somme de 8 et 2 = [ ] » | opération n°1 enregistrée, mais le LLM a mal restitué le résultat (voir § 5) |
| 6 | « Enregistre aussi le produit de 6 par 7, puis la division de 7 par 2 » | n°3 : produit 6×7 = 42 ; n°4 : division 7÷2 = 3,5 | deux appels d'outil successifs dans la même réponse |
| 7 | « Enregistre la racine de 9 » | `JE NE SAIS PAS.` | aucun outil « racine » : le LLM applique la consigne du prompt système |
| 8 | « Quelles opérations ai-je enregistrées ? » | liste des opérations n°1 à n°4 | outil `listerOperations` |
| 9 | « Et maintenant, multiplie le résultat de la première par 3 » | `30` | la **mémoire** de conversation a fourni le 10 |
| 10 | « Quelle est la capitale de la Tunisie ? » | `JE NE SAIS PAS.` | hors sujet : consigne du prompt système |

> 📷 **<img width="1861" height="965" alt="Capture d&#39;écran 2026-12-05 212003" src="https://github.com/user-attachments/assets/828b63b1-13a9-4c8a-8d6b-51017f41ea94" />
** – Q2 : « Combien font 8 plus 2 ? » → 10

> 📷 **<img width="1910" height="962" alt="Capture d&#39;écran 2026-12-05 212022" src="https://github.com/user-attachments/assets/20b1fcff-8a44-4dd0-97aa-7a732164efa2" />
** – Q3 : « Multiplie 6 par 7 » → 42

> 📷 **<img width="1913" height="983" alt="Capture d&#39;écran 2026-12-05 212040" src="https://github.com/user-attachments/assets/85834532-3774-4dff-8aec-8e8afe3f04ef" />
** – Q4 : « Divise 7 par 0 » → division par zéro impossible

> 📷 **<img width="1815" height="941" alt="Capture d&#39;écran 2026-12-05 212101" src="https://github.com/user-attachments/assets/ba0b994d-b46d-4395-ad00-83bf0a3aff35" />
** – Q5 : enregistrement de la somme de 8 et 2 (opération n°1)

> 📷 **<img width="1831" height="982" alt="Capture d&#39;écran 2026-12-05 212123" src="https://github.com/user-attachments/assets/b1df0c0f-1920-47f4-8db5-f3ba5e0fd91b" />
** – Q6 (première tentative, question incomplète) → « Opération enregistrée. Que souhaitez-vous faire ensuite ? »

> 📷 **<img width="1765" height="945" alt="Capture d&#39;écran 2026-12-05 212145" src="https://github.com/user-attachments/assets/7628a249-68b6-485b-b7e6-9c2ef438f8db" />
** – Q6 : produit de 6 par 7, puis division de 7 par 2 → opérations n°3 et n°4

> 📷 **<img width="1686" height="942" alt="Capture d&#39;écran 2026-12-05 212201" src="https://github.com/user-attachments/assets/c569b050-95af-4208-bef4-6971f31496b7" />
** – Q7 : « Enregistre la racine de 9 » → JE NE SAIS PAS

> 📷 **<img width="1840" height="935" alt="Capture d&#39;écran 2026-12-05 212221" src="https://github.com/user-attachments/assets/256c453c-3c75-4390-a66d-51abb255703b" />
** – Q8 : liste des opérations enregistrées

> 📷 **<img width="1810" height="960" alt="Capture d&#39;écran 2026-12-05 212245" src="https://github.com/user-attachments/assets/acdd1199-94d7-420c-80ae-e385aa6902a4" />
** – Q9 : « multiplie le résultat de la première par 3 » → 30 (mémoire)

> 📷 **<img width="1892" height="940" alt="Capture d&#39;écran 2026-12-05 212303" src="https://github.com/user-attachments/assets/2adc7cd4-512f-44bd-9762-c21f2129da8b" />
** – Q10 : capitale de la Tunisie → JE NE SAIS PAS

**Vérification REST :** `GET /operations` sur `historique-service` (8082) montre les opérations créées par l'agent : l'API REST et les outils MCP partagent le même `OperationService`.

> 📷 **<img width="1900" height="972" alt="Capture d&#39;écran 2026-12-05 212332" src="https://github.com/user-attachments/assets/c811496c-aa4f-49b1-b9ab-3a3d197abeb8" />
** – GET /operations (8082) : opérations créées par l'agent via MCP

### Partie E : ce que voit le LLM (DEBUG)

Ajout de `logging.level.org.springframework.ai=DEBUG` dans `assistant-service.properties`, puis `POST /actuator/refresh` : permet de voir dans la console le prompt envoyé, la définition des 7 outils, la demande d'appel d'outil renvoyée par Groq, le résultat de l'outil et la seconde requête vers Groq.

> 📷 **[À AJOUTER : capture de la console d'assistant-service en niveau DEBUG]**

### Partie F : l'agent derrière la passerelle

`ASSISTANT-SERVICE` étant inscrit dans Eureka, la passerelle (routes dynamiques) l'atteint automatiquement via `/assistant-service/**`. Ajout de l'entrée `assistant-service` dans `springdoc.swagger-ui.urls` de la passerelle.

Tests via la passerelle (port 8888) :
- `GET /assistant-service/outils` → les 7 outils ;
- `GET /historique-service/operations` → l'historique contient l'opération de soustraction 12 − 5 = 7 créée par l'agent ;
- `GET /calcul-service/calcul/produit?a=4&b=8` → `32` (REST inchangé à travers la passerelle).

> 📷 **<img width="1917" height="542" alt="Capture d&#39;écran 2026-12-05 215841" src="https://github.com/user-attachments/assets/2bdee6c5-6024-4641-8f5c-905f0167ce00" />

** – GET /assistant-service/outils via la passerelle (8888)

> 📷 **<img width="1807" height="962" alt="Capture d&#39;écran 2026-12-05 225104" src="https://github.com/user-attachments/assets/ae63b3d4-c824-4f40-bc0d-453726a17ad8" />
** – GET /historique-service/operations via la passerelle : opérations dont la soustraction 12−5 = 7

> 📷 **<img width="1290" height="468" alt="Capture d&#39;écran 2026-12-06 110609" src="https://github.com/user-attachments/assets/b9ea4e10-3202-43e3-8a30-218211007ed7" />
** – GET /calcul-service/calcul/produit?a=4&b=8 via la passerelle → 32

Pour l'agent comme pour les autres microservices, le client ne connaît qu'un seul port : **8888**.

**F.2 – Serveurs MCP derrière la passerelle (STATELESS).** *(À compléter si l'expérience a été faite : URL MCP changées en `http://localhost:8888/calcul-service` et `.../historique-service`, passage en `spring.ai.mcp.server.protocol=STATELESS`, traces `MCP somme` qui alternent entre 8081 et 8083.)*



---

## 4. Réponses aux questions

### Partie A
1. **Description vide ou trompeuse d'un outil ?** Le LLM ne voit que le nom, la description et les paramètres : il choisira le mauvais outil ou l'utilisera mal (ex. « additionne deux nombres » sur `division` → il l'appellera pour additionner).
2. **Pourquoi interdire au LLM de calculer ?** (a) Fiabilité : un LLM est probabiliste, il peut se tromper ou halluciner ; (b) rôle des microservices : la logique métier, les limites et la traçabilité sont dans `calcul-service`, pas dans l'agent.
3. **Clients existants affectés par MCP ?** Non : MCP est un troisième point d'entrée (`POST /mcp`), REST et gRPC sont inchangés. C'est un avantage des microservices : on ajoute un nouveau type de client sans toucher aux autres.
4. **Qui appelle `calcul-service` pour enregistrer ?** `historique-service`, via `CalculGrpcClient` (gRPC, instances trouvées dans Eureka, tour de rôle, TP6). Sans Groq, il resterait un contrôleur `/chat` sans « cerveau » ; les outils MCP resteraient utilisables par un autre client MCP.
5. **Propriétés et dépôt Git.** Dans le dépôt : nom du serveur MCP, URL des serveurs MCP, modèle, `base-url`, température. **Jamais** la clé d'API Groq : c'est un secret et le dépôt est lisible par quiconque atteint config-service.

### Partie B
- **B.1** : `CalculController`, `CalculGrpcService` et `CalculTools` délèguent tous à `Calculatrice` ; ils diffèrent par le protocole, le format et la gestion d'erreurs. On ne met pas `@McpTool` sur le contrôleur : formats de retour et d'erreurs différents (`ResponseEntity` vs texte pour le LLM), descriptions destinées au LLM, séparation des responsabilités.
- **B.2** : on lève une exception au message clair car c'est le **LLM** qui lira ce message pour l'expliquer à l'utilisateur ; un `-1` ou `0` serait pris pour un résultat valide.
- **B.3** : la limite est écrite à trois endroits ; on la centraliserait dans une classe `@ConfigurationProperties` partagée ou dans `Calculatrice`.

### Partie C
- **C.1** : communs : vérification de l'opérateur, calcul via gRPC, ajout à l'historique. On évite la duplication en déplaçant « vérifier + calculer + ajouter » dans `OperationService`.
- **C.2** : c'est `historique-service` qui doit garantir que le résultat enregistré est juste ; si l'agent transmettait un résultat, un LLM pourrait enregistrer une valeur inventée.

### Partie D
- **D.1** : ordre : Swagger → (passerelle) → assistant → HTTPS Groq → demande d'outil → `tools/call` MCP vers historique → Eureka (`getInstances`, métadonnée `grpc.port`) → gRPC vers une instance de calcul → réponse → HTTPS Groq → réponse finale. Une question avec deux outils = **3 allers-retours** vers Groq (un par outil + un final).
- **D.2** : les URL MCP sont écrites en dur (`localhost:8081`) et le client MCP ne consulte pas Eureka : toutes les traces `MCP somme` sont sur 8081. En revanche `CalculGrpcClient` utilise `DiscoveryClient` : les traces gRPC alternent entre 8081 et 8083.
- **D.3** : avec une autre `conversation`, la mémoire est différente : l'agent ne connaît pas « la première » opération. Pour qu'elle survive à un redémarrage : un `ChatMemoryRepository` JDBC.
- **D.4** : sans la phrase « tu ne calcules jamais toi-même », le LLM peut répondre directement sans appeler l'outil : plus de trace dans `calcul-service`.

### Partie E
- **E.1** : question 2 → **2 requêtes** vers Groq (demande d'outil, puis réponse avec le résultat) ; question 1 → 1 requête. La seconde contient en plus la demande d'appel d'outil et son résultat.
- **E.2** : avec des centaines d'outils, le prompt devient énorme : coût en jetons, latence, quotas atteints, et le LLM choisit moins bien.

### Partie F
- **F.1** : pour MCP, c'est la **passerelle** (avec Eureka) qui joue le rôle de LoadBalancer (TP4) ou de `CalculGrpcClient` (TP6).
- **F.2** : *sticky session* (affinité de session) dans la passerelle ; inconvénient : répartition moins équilibrée et perte de la session si l'instance tombe.
- **F.3** : un refresh ne change que ce qui est relu dynamiquement (`@RefreshScope`, `@ConfigurationProperties`, niveau de journalisation) ; ce qui est créé **une fois au démarrage** (serveur MCP, connexions du client MCP) demande un redémarrage.

---

## 5. Observations et difficultés

- **Non-déterminisme du LLM** : un LLM n'est pas déterministe, même avec une température basse (0.2). Observé :
  - Q5 : la réponse affiche « = [ ] » au lieu du résultat (10), alors que l'opération n°1 a bien été enregistrée avec le bon résultat par le microservice ;
  - Q6 : la première question, incomplète (« …puis »), a enregistré le produit (n°2) ; la question complète l'a enregistré à nouveau (n°3) : l'historique contient donc un doublon ;
  - Q7 : l'agent répond `JE NE SAIS PAS` (il n'a pas d'outil « racine ») au lieu d'expliquer un échec d'opérateur inconnu ;
  - la mise en forme des réponses varie (Markdown `**...**`, virgule ou point décimal).
- **Ce que le LLM ne peut pas fausser** : les calculs et l'enregistrement sont faits par les microservices (résultat exact, limites appliquées). Ce qui reste possible : mal interpréter la question, choisir un mauvais outil, mal restituer le résultat, enregistrer deux fois.
- **Adresses MCP en dur** : `localhost:8081` / `8082` ; l'instance 8083 est ignorée côté MCP (contournée en partie F par la passerelle).
- **Secret** : la clé Groq reste dans une variable d'environnement (`GROQ_API_KEY`) ; vérifier avant de pousser : `git grep gsk_` doit ne rien renvoyer, dans les deux dépôts.

## 6. Captures complémentaires à ajouter (demandées par le sujet)

- [ ] D.8 – Question 1 (« Bonjour, que sais-tu faire ? »)
- [ ] D.8 – Consoles montrant les traces `MCP ...` (assistant, historique, calcul) pour chaque question
- [ ] Console d'assistant-service au démarrage : connexion aux 2 serveurs MCP, `Tomcat started on port 8090`
- [ ] Étape E.1 : console en DEBUG (demande d'appel d'outil renvoyée par Groq + résultat)
- [ ] Étape F.1 : Swagger UI de la passerelle avec la définition `assistant-service` et `/actuator/gateway/routes`
- [ ] Étape F.2 : traces MCP alternées en mode STATELESS
- [ ] `git log --oneline` du dépôt `calculatrice-config-repo` (commits B.3, C.3, D.4, E.1, F.2)
- [ ] Fenêtre *Services* d'IntelliJ : 7 programmes (8761, 9999, 8081, 8083, 8082, 8090, 8888)
