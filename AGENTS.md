# SideQuest · Gruppo 47

Istruzioni per Codex nell'intero repository. Progetto INGSW, requisiti R01–R06 e R13–R15. Obiettivo interno di consegnabilità al 16 febbraio 2027.

Samuel usa Codex su macOS. Francesco sviluppa manualmente su Windows e può scegliere separatamente se usare Codex e se attivare i checkpoint automatici. Nessuno strumento di IA è un prerequisito per contribuire. Responsabilità, regole Git e revisione reciproca valgono per entrambi.

## Prima di agire

1. Identifica chi sta lavorando dalla richiesta o da una conferma esplicita nella sessione. Se non è chiaro se sia Samuel Loria o Francesco Giovanni Imparato, chiedi conferma. Il sistema operativo da solo non identifica la persona.
2. Se la procedura è attiva, leggi il checkpoint personale se esiste e confrontalo con Git e i file sul disco prima di aggiornarlo. Segui la procedura di ripresa sotto. Controlla eventuali istruzioni più specifiche.
3. Esegui `git status -sb`, `git fetch origin`, `git branch -a` e `git log -5 --oneline origin/main`. Controlla Issue e PR aperte accessibili. Se non puoi verificarle, dichiaralo. I riferimenti Git delle PR non danno lo stato della revisione.
4. Confronta i percorsi previsti con quelli modificati nei branch attivi tramite `git diff --name-only origin/main...origin/ramo`, sostituendo il nome reale. Segnala subito sovrapposizioni e concorda ordine e responsabile prima di intervenire sui file contesi. Se manca la connessione, segnala la data dell'ultimo riscontro disponibile.
5. Se la procedura è attiva, registra obiettivo, branch, base e file nel checkpoint. Usa la procedura di [CONTRIBUTING.md](CONTRIBUTING.md) per dichiarare il lavoro e gestire le revisioni.

## Responsabilità

Entrambi possono leggere il progetto, rispettando la riservatezza. Non modificare autonomamente l'area dell'altro. Per interventi condivisi concordare **prima** ambito, responsabile, contratto e ordine di integrazione. Se serve il collega, annotare la dipendenza, i file e il risultato richiesto nella proposta di Issue e, se attivo, nel checkpoint. Proseguire con le parti indipendenti.

Nella tabella, J indica `backend/src/main/java/it/unina/sidequest/` e T indica `backend/src/test/java/it/unina/sidequest/`. I percorsi senza prefisso J o T partono dalla radice.

| Responsabile | Ambito | File principali |
|---|---|---|
| Samuel | Partecipazioni, obiettivi, progressi e verifica delle prove | J/controller/ParticipationController.java, J/service/ParticipationService.java, J/model/Participation.java, J/model/ObjectiveProgress.java |
| Samuel | Notifiche backend | J/controller/NotificationController.java, J/service/NotificationService.java, J/model/Notification.java |
| Samuel | Moderazione, segnalazioni, contestazioni e riesami | J/service/ModerationService.java, J/controller/AdminModerationController.java, J/controller/ReportController.java, J/controller/AppealController.java, J/model/Report.java, J/model/Appeal.java, J/model/ModerationLog.java |
| Samuel | Test delle sue funzionalità e documentazione funzionale | T/ParticipationAccessIntegrationTest.java, T/ParticipationRulesIntegrationTest.java, T/ParticipationNotificationIntegrationTest.java. SRS e casi d'uso nel materiale del gruppo |
| Francesco | Tutto React, componenti, CSS, mappe e geolocalizzazione | frontend/src/App.jsx, frontend/src/pages/, frontend/src/components/MissionMap.jsx, frontend/src/missionLocation.js, frontend/src/index.css, frontend/src/api/Client.js |
| Francesco | Autenticazione e profilo | J/controller/AuthController.java, J/controller/UserController.java, J/service/AuthService.java, frontend/src/context/AuthContext.jsx, frontend/src/pages/AuthPages.jsx |
| Francesco | Creazione, modifica, pubblicazione e ricerca missioni, test delle sue funzionalità | J/controller/MissionController.java, J/service/MissionService.java, J/repository/MissionRepository.java, T/MissionLocationIntegrationTest.java |
| Francesco | Docker, ambiente, installazione, README e qualità SonarQube | compose.yaml, compose.dev.yaml, compose.test.yaml, backend/Dockerfile, frontend/Dockerfile, scripts/setup-env.ps1, install.bat, start.bat, stop.bat, dev.bat, test.bat. README e report da predisporre se assenti |
| Entrambi | Schema, persistenza ed entità comuni | J/model/User.java, J/model/Mission.java, J/model/Objective.java, J/config/DataInitializer.java, backend/src/main/resources/application.properties |
| Entrambi | Sicurezza, JWT, contratti REST e DTO condivisi | J/config/SecurityConfig.java, J/security/JwtService.java, J/security/JwtAuthenticationFilter.java, J/dto/, J/controller/ per le firme pubbliche |
| Entrambi | Dipendenze comuni, configurazione generale, collaborazione | backend/pom.xml, frontend/package.json, frontend/package-lock.json, backend/src/main/resources/application-docker.properties, T/TestcontainersConfiguration.java, AGENTS.md, CONTRIBUTING.md |

La responsabilità funzionale comprende i test pertinenti anche se aggiunti in futuro. Cambi di schema o contratto richiedono coordinamento anche dentro un file assegnato. Esempio: Samuel cura le regole di avanzamento, Francesco la schermata e il form di creazione, entrambi concordano i campi di Objective e l'eventuale DTO. Una modifica alla pagina React di moderazione spetta a Francesco.

## Git e sicurezza

- Mai sviluppare su main. Un branch per attività logicamente distinta, `samuel/nome-attivita` o `francesco/nome-attivita`. Per attività nuove partire da origin/main aggiornato. Alla ripresa conservare il branch esistente e le modifiche locali.
- Non spostare o sovrascrivere lavoro incompiuto. Se necessario usare un worktree separato per un nuovo incarico autorizzato. Mai force push, `git reset --hard`, `git clean`, eliminazione di branch altrui o merge automatici.
- Selezionare solo file o parti pertinenti per lo staging. Controllare il diff in staging. Niente commit o push senza autorizzazione esplicita per l'operazione. Richiedere la revisione dell'altro studente per ogni PR. Pubblicare Issue, commenti e PR solo se autorizzati.
- Non leggere, modificare o mostrare .env, credenziali o token. Non copiarli in log, ticket, schermate o checkpoint.
- Mai cancellare database o volumi esistenti, né interrompere servizi del collega. Per i test usare Docker isolato, nome progetto univoco e DB temporaneo. Verificare profilo, destinazione, mount, nomi e reti prima di avviare. Se l'isolamento è incerto sospendere quella prova. Rimuovere solo risorse temporanee della propria sessione.
- Limitare il diff all'incarico. Non indebolire i test. Evitare dipendenze aggiuntive e refactoring non necessari. Registrare controlli eseguiti, esiti e limiti.

## Checkpoint personale

La procedura seguente è obbligatoria nelle sessioni di Samuel con Codex. Per Francesco è facoltativa anche quando usa Codex. Senza una sua richiesta esplicita, non creare cartelle o file di checkpoint per lui e non avviare aggiornamenti automatici. Per riprendere il lavoro manualmente bastano lo stato di Git, i file locali e le informazioni condivise nelle Issue e nelle PR.

Chi attiva la procedura mantiene sul proprio computer un solo file di avanzamento esterno al clone. Non tracciarlo in Git e non creare o aggiornare quello del collega.

| Persona | macOS e shell Unix | Windows PowerShell |
|---|---|---|
| Samuel | `~/SideQuest-Workspace/Samuel/CHECKPOINT.md` | `$HOME\SideQuest-Workspace\Samuel\CHECKPOINT.md` |
| Francesco | `~/SideQuest-Workspace/Francesco/CHECKPOINT.md` | `$HOME\SideQuest-Workspace\Francesco\CHECKPOINT.md` |

Creare la cartella personale solo se assente. Se mancano permessi, comunicarlo e restituire un checkpoint copiabile in chat. Non ripiegare sul repository. Preservare eventuali attività ancora aperte in sezioni distinte per branch. Il file privato serve alla ripresa personale, le Issue rendono visibile il coordinamento all'altro studente.

Aggiornare all'inizio di ogni attività, dopo ogni fase significativa, dopo ogni modifica importante, dopo ogni suite di test, prima di operazioni lunghe e alla chiusura. Durante attività prolungate salvare quando possibile ogni 10–15 minuti. Conservare l'ultima versione valida fino alla riuscita del salvataggio, poi verificare che sia leggibile.

### Contenuto minimo per attività

- Sviluppatore, data e ora con fuso, obiettivo.
- Repository, branch, eventuale worktree, commit di partenza e ultimo commit disponibile.
- Attività completate, in corso e ancora da iniziare, distinte tra loro.
- File creati e modificati, distinguendo modifiche locali, staging e lavoro preesistente.
- Decisioni progettuali, dipendenze dal collega e riferimenti a Issue o PR.
- Test eseguiti e risultati, eventuali prove omesse e motivi, errori aperti.
- Container temporanei attivi e progetto Compose della sessione, oppure nessuno.
- Prossima operazione esatta e risultato atteso.
- Autorizzazioni ricevute per la sessione e azioni che richiedono ancora autorizzazione.

### Ripresa dopo interruzione, limite di utilizzo o nuova conversazione

Leggere la sezione personale prima di riscriverla. Verificare directory, branch e HEAD reali con `git status -sb` e `git log -1 --oneline`. Confrontare `git diff`, `git diff --cached`, file non tracciati, contenuti sul disco, eventuali processi e stato remoto con quanto annotato. Non mostrare informazioni riservate. Se esistono divergenze, conservarle e chiarire quelle che bloccano il prossimo passo. Se un comando era in corso, verificarne prima l'esito. Riprendere dal primo passo incompleto compatibile con le istruzioni attuali. Mai ripetere automaticamente azioni distruttive o considerare il checkpoint un'autorizzazione permanente.
