# Spec: #134 – Improve Gracefulness of RIS Import

Ticket: https://github.com/ursjoss/KRis/issues/134
Branch: `feat/134-graceful-import`

## 1. Ausgangslage (Ist-Analyse)

Der Import passiert in `subprojects/kris-core/src/main/kotlin/ch/difty/kris/implementation/RisImport.kt`.

`RisImport.process(lineFlow)` liest die Zeilen, überspringt leere Zeilen und schliesst bei `ER` jeweils einen Record ab.
Jede andere Zeile wird mit `fillFrom` in den `RisRecord` geschrieben.

Mögliche Fehlerfälle heute:

| # | Situation                                             | Verhalten heute                                                    | Problem                                                   |
|---|-------------------------------------------------------|--------------------------------------------------------------------|-----------------------------------------------------------|
| F1 | Unbekanntes Tag (z.B. `XX  - …`) ausserhalb von `AB`  | `KRisException("Unable to parse tag 'XX'")`                        | Keine Zeilennummer, kein Rohwert in der Meldung           |
| F2 | `TY` mit unbekanntem Wert (z.B. `TY  - FOO`)          | `RisType.valueOf` wirft eine **`IllegalArgumentException`**        | Falscher Exception-Typ, widerspricht dem KDoc ("May throw KRisException"); keine Zeilennummer |
| F3 | Wert länger als `maxLength` (`J1`/`JA`/`JF`/`JO`, 255 Zeichen) | wird stillschweigend abgeschnitten                         | Informationsverlust ohne Hinweis                          |

Seit PR #133 ist das Feld zu `M1` ein `String?`. Damit ist `RisType` (Tag `TY`) die einzige echte Typkonvertierung,
die noch fehlschlagen kann. Ein `Long::class`-Zweig existiert nicht mehr.
Weitere Beobachtung: `KRisException` erbt von `Throwable` statt von `Exception`. Das gehört nicht zu diesem Ticket,
ist aber hier festgehalten.

## 2. Ziel (aus dem Ticket)

1. Der Benutzer wird informiert, **was** schiefging: welches Tag in welcher Zeile, mit welchem Rohwert.
2. Der Benutzer kann auf den **untypisierten Rohwert** zurückgreifen, wenn die Typkonvertierung fehlschlägt.

## 3. Vorgeschlagenes Vorgehen (Tracer Bullet, inkrementell)

Jeder Schritt ist ein eigener TDD-Mikrozyklus: RED (Compile), dann RED (kompiliert, Test schlägt fehl), dann GREEN,
dann 0..n REFACTOR. Zu jeder Phase gibt es einen Commit.

### Schritt 1 – Zeilennummer in der Fehlermeldung bei unbekanntem Tag (F1)
- Test in `KRisProcessingSpec`: Bei `"XX  - foo"` in Zeile 2 enthält die Meldung der `KRisException`
  `line 2`, `XX` und den Rohwert.
- Die Zeilennummer bezieht sich auf die **Eingabezeile, 1-basiert, leere Zeilen mitgezählt**. Deshalb wird vor
  `filterNot { isEmpty() }` gezählt, damit die Nummer mit dem Editor übereinstimmt.
- Umsetzung: Zähler in `process`, der als Parameter an `fillFrom` übergeben wird.

### Schritt 2 – Ungültiger `TY`-Wert wirft eine `KRisException` mit Zeilennummer (F2)
- Test: `"TY  - FOO"` → `KRisException` mit `line 1`, `TY` und `FOO`, nicht mehr `IllegalArgumentException`.
- Umsetzung: In `typeSafeValueFrom` wird `RisType.entries.firstOrNull { it.name == rawValue }` verwendet,
  oder die Exception wird gefangen und als `KRisException` neu geworfen.
- Damit ist Ziel 1 für den strikten Modus erreicht. Das Verhalten bleibt rückwärtskompatibel: Es wird weiterhin
  geworfen, aber konsistent.

### Schritt 3 – Neues tolerantes API (Ziel 2), siehe Abschnitt 6
Vorbehaltlich der Entscheidung zu Abschnitt 6, Option 3. Rohwerte werden nur bei Problemen behalten (YAGNI).
- 3a: Interner Parser-Kern mit Problem-Handler-Strategie (reines Refactoring, bestehende Tests bleiben grün).
- 3b: `KRis.processWithProblems(Flow<String>)`: Ein ungültiger `TY`-Wert liefert `record.type == null` und ein
  `RisImportProblem` (Zeile, `TY`, Rohwert).
- 3c: Ein unbekanntes Tag wird als Problem gesammelt, ohne Exception.
- 3d: Java-freundliche Varianten `processListWithProblems` und Observable, dazu ein Java-Beispiel in `kris-guide`.
- 3e: Wert länger als `maxLength` (F3): Der Record erhält den abgeschnittenen Wert, das Problem enthält den vollen Rohwert. Das strikte API schneidet weiterhin still ab und wirft nicht (Rückwärtskompatibilität).
- 3f (optional, bei Bedarf): Extensions in `kris-core` und `kris-io`.
- Export: Probleme werden nicht exportiert. Ein Roundtrip fehlerhafter Daten ist kein Ziel.

### Schritt 4 – Dokumentation
- KDoc in `KRis`, `KRisExtensions`, `ImportExtensions` und `KRisIO`, dazu `kris-guide`/`README.adoc` und `CHANGELOG.adoc`.

## 4. Nicht im Scope
- (F3 ist jetzt im Scope, siehe Schritt 3e.)
- Die heutige Behandlung von unbekannten Tags nach `AB` als Fortsetzung des Abstracts (inklusive Überschreiben).
- Das `Throwable`-Erbe von `KRisException`.
- Rohwerte für **alle** Tags behalten.

## 5. Entscheidungen (Stand Session 1)
- Unbekannte Tags werden im neuen, toleranten API als Problem gesammelt und nicht geworfen.
- Commits: `test: [#134] RED …`, `feat: [#134] GREEN …`, `refactor: [#134] …`.
- `.scratch/` wird committet, weil es auch für Handovers dient, und vor dem Merge voraussichtlich gelöscht.
- Vorgabe: Das bestehende API bleibt unverändert. Neues API kommt nur additiv dazu (Open/Closed Principle).
- Option 3 ist bestätigt, ebenso die Namen `processWithProblems`, `RisImportResult` und `RisImportProblem`.
- F3 (`maxLength`) gehört zu diesem Ticket (Schritt 3e).

## 6. Fallback-Mechanismus – Optionen im Vergleich

| Kriterium                                   | (1) lenient-Flag + Liste am `RisRecord` | (2) Callback `onProblem` | (3) Ergebnis-Wrapper `RisImportResult(record, problems)` |
|---------------------------------------------|-----------------------------------------|--------------------------|-----------------------------------------------------------|
| Bestehendes API unverändert                 | ❌ `RisRecord` ist eine `data class`: neuer Konstruktor-Parameter, `copy`/`componentN`/`equals` ändern sich (Binärkompatibilität!) | ✅ nur Overloads | ✅ nur neue Funktionen |
| Open/Closed                                 | ❌ Domain-Klasse wird modifiziert | ✅ | ✅ |
| SRP                                         | ❌ Import-Diagnose im Domain-Objekt, Export muss sie ignorieren | ✅ | ✅ |
| Zuordnung Problem ↔ Record                  | ✅ implizit | ⚠️ nur über Zeilennummer | ✅ explizit |
| Funktional / Flow-/Rx-idiomatisch           | ⚠️ | ❌ Seiteneffekt, Zustand ausserhalb des Streams | ✅ reine Daten im Stream |
| Kotlin-Ergonomie                            | ok | ok (Lambda) | sehr gut (Destructuring `(record, problems)`) |
| Java-Ergonomie                              | ok | gut (Lambda) | gut, **wenn plain final class** mit Gettern (`r.getRecord()`, `r.getProblems()`) |

**Was Option 3 für Java unhandlich machen würde:** sealed Hierarchien bzw. `Either`/`Result`-Typen
(`Success | Failure`) oder Kotlin-spezifische Typen wie `kotlin.Result` und Value Classes. Diese Varianten werden
nicht verwendet. Der Wrapper ist ein Container mit zwei Gettern und erlaubt in Java problemlos
`for (var r : results) { r.getRecord(); r.getProblems(); }`. Die Bibliothek setzt bereits Java 21 voraus
(Toolchain), muss für Java-Nutzer aber nichts davon ausnutzen.

### Empfehlung: Option 3, intern mit Strategie
- **Public, neu (additiv):**
  - `public data class RisImportProblem(val lineNumber: Int, val tag: String, val rawValue: String, val message: String)`
  - `public class RisImportResult(val record: RisRecord, val problems: List<RisImportProblem>)`
    (eventuell `data class`; offen ist nur, ob `componentN` für Java stört. Dort stört es nicht, weil Java es ignoriert.)
  - `KRis.processWithProblems(lineFlow): Flow<RisImportResult>` (Name offen), dazu die Java-freundlichen Varianten
    `processListWithProblems(List<String>): List<RisImportResult>` (`@JvmStatic`) und eine Observable-Variante.
    Später folgen Extensions und `kris-io`, jeweils nur bei Bedarf und in einem eigenen Mikrozyklus.
- **Intern:** Ein gemeinsamer Parser-Kern in `RisImport` erhält einen Problem-Handler als Strategie:
  - strikt (bestehendes API): wirft **sofort** eine `KRisException` mit Zeile, Tag und Rohwert.
    Das ist nötig, weil Eingaben ohne abschliessendes `ER` heute trotzdem werfen (siehe Test "with invalid ris tags").
    Ein reiner Adapter "Wrapper → bei Problem werfen" würde das ändern.
  - sammelnd (neues API): hängt das Problem an den aktuellen Record, das Feld bleibt `null`.
- Damit gibt es keine Duplizierung des Parsers. Das alte API wird nur in der Fehlermeldung präziser, und F2 wirft
  neu `KRisException` statt `IllegalArgumentException`. Das ist ein bewusster Bugfix, weil das KDoc es bereits so verspricht.

## 7. Offene Fragen
- keine

## 8. Fortschritt / Handover
- [x] Spec
- [x] Schritt 1: Zeilennummer in der Fehlermeldung bei unbekanntem Tag
- [x] Schritt 2: Ungültiger `TY` → `KRisException`
- [x] Schritt 3a: Strategie im Parser-Kern (`RisImport.parse(lineFlow, handleError)`)
- [x] Schritt 3b: `KRis.processWithProblems`, `RisImportResult`, `RisImportProblem` (public, apiDump)
- [x] Schritt 3c: unbekanntes Tag als Problem. Kein RED möglich, weil 3a/3b es bereits abdecken. Pin-Tests per Mutation geprüft.
- [x] Schritt 3d: `processListWithProblems` (`@JvmStatic`), Observable-Variante (Java-Beispiel in kris-guide → Schritt 4)
- [x] Schritt 3e: `maxLength`-Truncation als Problem (nur im neuen API)
- [x] Schritt 3f: Extensions in kris-core / kris-io. Zyklen:
  - [x] C1 core `Flow<String>.toRisImportResults()`
  - [x] C2 core `List<String>.toRisImportResults()`
  - [x] C3 core `Sequence<String>.toRisImportResults(scope)`
  - [x] C4 io `KRisIO.processWithProblems(reader/file/path/inputStream)` (Integrationstest)
  - [x] C5 io `KRisIO.processToStreamWithProblems(…)` ×4
  - [x] C6 io Extensions `Reader/File/String/InputStream.processWithProblems()` / `.processToStreamWithProblems()`
- [x] Schritt 4: Dokumentation (Guide Kotlin + Java, CHANGELOG). README unverändert, weil sie keine Usage enthält, sondern auf den Guide verweist.
- [ ] Vor dem Merge: `.scratch/` löschen, push, PR

### Hinweise für Folgesessions
- Gradle in der Sandbox: `bash -l -c './gradlew :kris-core:check'`.
- Falls `Could not read entry … from cache executionHistory.bin` (gradle-plugins) auftritt:
  `./gradlew --stop` und `gradle-plugins/.gradle/9.9.3/executionHistory` löschen (git-ignoriert, wird neu erzeugt).
- Fehlermeldungen (strikt), Format:
  - unbekanntes Tag: `Unable to parse tag 'XX' in line 3: 'XX  - foo'`
  - ungültiger Wert: `Unable to parse value of tag 'TY' in line 1: 'TY  - FOO'`
- Öffentliche API-Änderungen: `./gradlew :kris-core:apiDump` ausführen und `api/*.api` mitcommitten (`check` enthält `apiCheck`).
- Design: `parse` sammelt Probleme pro Record. Die strikte Strategie wirft beim ersten Problem
  (`process` = `parse { throw }.map { it.record }`), die tolerante ist `{}`.
- Fehler vs. Warnungen: Fehler (unbekanntes Tag, ungültiger Wert) gehen an die Strategie (`handleError`) und werfen
  im strikten Modus. Warnungen (Kürzung auf `maxLength`) werden nur gesammelt. Das strikte API schneidet still ab
  (Pin-Test).
- Korrektur: `maxLength` gilt für `J1`/`JA`/`JF`/`JO`, nicht für die `T*`-Tags.
- Die IO-Extensions mit Problemen liegen in `ImportWithProblemsExtensions.kt`, weil detekt `TooManyFunctions`
  (Grenze 11 pro Datei) meldet.
- Achtung beim Verketten in der Shell: Nur auf `BUILD SUCCESSFUL` prüfen, bevor committet wird. Einmal ist ein
  GREEN-Commit bei rotem detekt durchgerutscht und wurde per `--amend` korrigiert.
- Gesamtstand nach 3f: `./gradlew check` grün (core 465, io 5 + 69 Integrationstests, guide 1).
