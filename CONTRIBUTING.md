# Collaborare a SideQuest

Gruppo 47 · Ingegneria del Software · R01–R06 e R13–R15 · Obiettivo interno 16 febbraio 2027.

## Chi segue cosa

| Sviluppatore | Responsabilità | Revisore |
|---|---|---|
| Samuel Loria | Partecipazioni, obiettivi e progressi, prove, notifiche backend, moderazione, segnalazioni, ricorsi, test di queste funzioni e documentazione funzionale | Francesco |
| Francesco Giovanni Imparato | React e CSS, autenticazione e profilo, missioni e ricerca, mappe, Docker, installazione, README, SonarQube e test delle sue aree | Samuel |

La mappa dei percorsi e le regole per Codex sono in [AGENTS.md](AGENTS.md). Ognuno può leggere il codice di entrambi. Per modifiche all'area del collega, descrivere la dipendenza e lasciargli la parte di sua competenza. Concordare prima le modifiche a schema dati, entità comuni, sicurezza e JWT, API e DTO condivisi, dipendenze, configurazione generale e regole del gruppo.

## 1. Iniziare o riprendere una sessione

Samuel usa Codex su macOS. Francesco sviluppa manualmente su Windows e può seguire questa guida con Git e GitHub, senza installare strumenti di IA né mantenere un checkpoint. Se sceglie di usare Codex, i checkpoint automatici restano facoltativi.

Alla ripresa controllare il branch, i file locali e gli aggiornamenti di Issue e PR. Chi usa Codex indica il proprio nome e obiettivo. Se il checkpoint è attivo, confrontarlo con lo stato effettivo prima di aggiornarlo.

Questi comandi funzionano nella radice del clone sia in zsh su macOS sia in PowerShell su Windows.

```sh
git status -sb
git log -1 --oneline
git diff --stat
git diff --cached --stat
git fetch origin
git branch -a
git log -5 --oneline origin/main
```

Se il fetch fallisce, segnalare che i riferimenti locali potrebbero essere datati. Verificare anche i file non tracciati. Non cambiare branch con lavoro incompiuto per iniziare un'altra attività. Riprenderlo sul suo branch oppure usare un worktree separato per l'attività distinta. Non azzerare o nascondere le modifiche del collega.

## 2. Dichiarare l'attività su GitHub

Controllare Issue e PR aperte anche dall'interfaccia web. Cercare per funzione e nome file. Per i branch attivi usare, ad esempio, `git diff --name-only origin/main...origin/fix/participation-reliability` se quel riferimento esiste. `git ls-remote origin 'refs/pull/*/head'` mostra riferimenti, senza indicare quali PR siano aperte. Se manca accesso annotare il limite.

Per una nuova attività creare o aggiornare una GitHub Issue prima di modificare i file. Assegnarla a chi la segue, se possibile. Esempio di testo da adattare:

```text
Titolo [Samuel] Rendere coerente il riesame delle sanzioni
Stato In corso
Branch samuel/riesame-sanzioni
File ModerationService.java e relativi test
Dipendenza Confermare con Francesco se occorrono nuovi campi nel DTO
Criterio Un riesame precedente non annulla una sanzione più recente
Prossimo passo Riprodurre il caso con due segnalazioni
```

Aggiornare lo stato a «Bloccata» o «In revisione» quando cambia. Collegare la PR e chiudere solo dopo integrazione e verifica. Il checkpoint locale non è visibile al collega. Se Codex non è autorizzato a pubblicare, prepara il testo per lo sviluppatore. Se l'Issue non è accessibile, usare il canale concordato dal gruppo per il coordinamento e proseguire sulle sole parti indipendenti.

Se entrambi hanno indicato lo stesso file, confrontare i cambi previsti prima di scrivere. Per esempio, per un nuovo campo di una missione concordare nome, tipo, obbligatorietà, valori predefiniti e casi di test. Scegliere una persona per il DTO, annotare chi aggiorna UI e servizio e l'ordine delle PR. Condividere l'accordo nell'Issue. Non cambiare insieme il medesimo contratto su due branch indipendenti.

## 3. Creare un branch per una nuova attività

Usare un nome breve in minuscolo con trattini, prefisso personale e una sola attività per branch. Mai lavorare direttamente su main. Da clone pulito e dopo il fetch, scegliere un solo esempio. Il prefisso dipende dalla persona, non dalla piattaforma.

**macOS, esempio di Samuel**

```sh
git switch --no-track -c samuel/riesame-sanzioni origin/main
git status -sb
```

**Windows PowerShell, esempio di Francesco**

```powershell
git switch --no-track -c francesco/filtro-disponibilita origin/main
git status -sb
```

Per un branch locale già esistente e con albero pulito usare `git switch nome-branch` sostituendo il nome reale. Se la sessione è già sul branch giusto, conservarlo. Evitare di ricreare attività aperte. Se attivo, aggiornare il checkpoint personale con la base e il primo passo.

## 4. Verificare e preparare i commit

Limitare il lavoro all'Issue. Non modificare o mostrare .env, credenziali o token. Non indebolire i test. Per il backend usare compose.test.yaml con un nome di progetto nuovo per ogni sessione. Controllare prima che il profilo docker-test punti a db-test, che i dati siano temporanei e che non siano coinvolti servizi o volumi preesistenti. Non arrestare l'ambiente applicativo. Per il frontend verificare build e lint. Per sola documentazione controllare percorsi, collegamenti e diff.

Usare messaggi brevi con tipo, area e azione, per esempio `fix(moderation): preserve later sanctions`, `test(missions): cover availability filters` o `docs(collaboration): document session handoff`. Ogni commit deve avere uno scopo chiaro e lasciare il progetto compilabile.

Esempio per una modifica al solo servizio di moderazione, valido anche in PowerShell. Verificare prima che lo staging non contenga lavoro estraneo. Usare `git add -p` per selezionare singole parti di un file già tracciato.

```sh
git diff --check
git add -- backend/src/main/java/it/unina/sidequest/service/ModerationService.java
git diff --cached --stat
git diff --cached --check
git diff --cached
```

Controllare anche i file nuovi dopo lo staging. Niente aggiunte indiscriminate. Solo dopo autorizzazione distinta per commit e pubblicazione, esempi:

```sh
git commit -m "fix(moderation): preserve later sanctions"
git push -u origin samuel/riesame-sanzioni
```

## 5. Pull Request, revisione e conflitti

Dopo il push autorizzato aprire su GitHub una PR dal branch personale verso main, se autorizzati. Collegare l'Issue. Riportare obiettivo, file, decisioni su aree comuni, prove con risultati, limiti e schermate prive di dati riservati se utili. Richiedere esplicitamente la revisione all'altro studente. Il revisore confronta diff e requisito, controlla contratti e test, riproduce il flusso principale e segnala eventuali correzioni. L'autore risponde sullo stesso branch. Integrare solo con decisione esplicita dopo la revisione, senza merge automatici.

Se main avanza, rifare fetch e confrontare `git diff --name-only HEAD...origin/main` con `git diff --name-only origin/main...HEAD`. Se emerge un conflitto, fermare la parte coinvolta, identificare insieme il comportamento da conservare e scegliere chi risolve. Non avviare integrazioni automatiche. Se Git segnala già file in conflitto, elencarli con `git diff --name-only --diff-filter=U`. Dopo una risoluzione concordata controllare le singole modifiche, rieseguire le prove pertinenti e richiedere nuova revisione. Vietati force push, `git reset --hard`, `git clean` ed eliminazione di branch altrui.

## 6. Chiudere la sessione

- Controllare `git status -sb`, `git diff --stat`, `git diff --cached --stat` e ultimo commit. Distinguere lavoro locale da ciò che è visibile sul remoto.
- Annotare prove, errori, dipendenze e primo passo eseguibile. Chiudere solo le risorse temporanee della propria sessione. Non cancellare database o volumi preesistenti.
- Aggiornare l'Issue se autorizzati, indicando cosa resta da fare e gli eventuali blocchi. Per il lavoro manuale di Francesco questo passaggio conclude la sessione.
- Nelle sessioni di Samuel con Codex e solo su richiesta di Francesco nelle sue sessioni, seguire la [procedura di checkpoint personale](AGENTS.md#checkpoint-personale) durante il lavoro e alla chiusura.
