# App Animadex

L'app Android autour d'**Animadex**, un carnet d'oiseaux qui vit en artefact claude.ai. Animadex est la page
(identification, carnet, données) ; cette app en est les mains : elle l'affiche en plein écran et lui donne ce
qu'un artefact n'a pas, le réseau, l'appareil photo et la position. Sans réseau, elle photographie seule et garde
les photos jusqu'à ce qu'Animadex les reprenne.

Ce dépôt est public exprès : il ne contient que le code de l'app et ses releases, pour que l'app installée trouve
ses mises à jour sans mot de passe. Aucune donnée personnelle ici ; Animadex et ses données restent privés sur
claude.ai, les notes du projet dans un dépôt privé.

## Installer et mettre à jour

- Première installation : ouvrir la dernière release (Releases, à droite), télécharger le `.apk`, autoriser
  l'installation.
- Mises à jour : l'app lit la dernière release de ce dépôt au démarrage (puis au plus toutes les 30 minutes au
  retour dans l'app) et propose de l'installer. Android demande une fois d'autoriser Animadex à installer ses
  mises à jour.

## Le lien de l'artefact

Donné à la construction : `gradle assembleRelease -PartifactUrl=https://claude.ai/artifact/<id>` (champ
`BuildConfig.ARTIFACT_URL`, vide par défaut). L'app ne garde qu'un lien `https://claude.ai/artifact/<id>` ou
`https://claude.ai/code/artifact/<id>` (`core/ArtifactLink`). Vide ou autre chose, elle montre « Animadex arrive
bientôt » et ne charge aucune page ; elle vérifie quand même les mises à jour, et c'est une release qui apporte le
lien.

## APK de test

Pour essayer Animadex sur un téléphone avant que la clé de signature existe :
`gh workflow run test-apk.yml -R damienburglin-cyber/Animadex-app -f artifact_url=https://claude.ai/artifact/<id>`,
puis télécharger `animadex-test-<version>.apk` dans les artefacts du run (Actions ; un zip qui contient l'APK), ou
`gh run download -R damienburglin-cyber/Animadex-app`.

Cette APK s'appelle « Animadex test » (paquet `fr.animadex.app.test`) : elle s'installe à côté de la vraie app
sans la remplacer, avec sa propre session claude.ai et ses propres photos gardées. Elle est signée par la clé de
debug d'Android, jamais par la clé privée, et ne propose aucune mise à jour. Aucune release, aucun tag. La
désinstaller efface ses photos gardées.

## Comment elle est construite

`.github/workflows/release.yml`, à chaque push : tests JVM (`gradle test`), puis APK signée. Quand la
`versionName` de `app/build.gradle` n'a pas encore de release, il publie `v<versionName>` avec
`animadex-<version>.apk` et la section correspondante de `CHANGELOG.md`. Pour publier : augmenter `versionCode`
et `versionName`, ajouter une section à `CHANGELOG.md`, pousser. Un test en échec : aucune release.

Tests en local, sans Android SDK ni Gradle :

- `tools/jvm-test.sh` (JDK 11 ou plus) : les tests JUnit 4 de `app/src/test`, sur la logique sans Android
  (`fr.animadex.app.core`), après une compilation de contrôle contre l'org.json d'Android. Les jars viennent de
  Maven Central dans `.tools/`, ignoré par git.
- `JDK=/chemin/vers/jdk17+ tools/android-check.sh` : compile toute l'app contre les classes d'Android 14
  (contrôle de compilation seulement, environ 140 Mo téléchargés une fois).

JUnit 4 et org.json servent aux tests seulement : l'APK n'en contient aucune classe.

## Signature

L'APK est signée dès la 0.1.0 par une clé privée, la même d'une release à l'autre, pour que chaque version
s'installe par-dessus la précédente sans perdre la session claude.ai ni les photos gardées. La clé n'est jamais
dans ce dépôt : le workflow la lit dans les secrets `ANIMADEX_KEYSTORE_B64` (le fichier PKCS12 en base64) et
`ANIMADEX_KEYSTORE_PASSWORD`, alias `animadex`. Sans ces secrets, le workflow échoue et ne publie rien ; il ne
signe jamais avec une clé de debug.

Créer la clé, une fois, avant la première release (sur son ordinateur ; personne d'autre ne voit la clé ni le
mot de passe) :

1. `keytool -genkeypair -storetype PKCS12 -keystore animadex-release.p12 -alias animadex -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Animadex"`
   (le `keytool` d'Android Studio convient), avec un mot de passe long, saisi à l'invite.
2. Ranger `animadex-release.p12` et le mot de passe dans un coffre (gestionnaire de mots de passe) : clé perdue,
   plus de mise à jour sans désinstaller, donc sans perdre les photos gardées.
3. Créer les deux secrets du dépôt : `ANIMADEX_KEYSTORE_B64` avec la sortie de `base64 -i animadex-release.p12`,
   et `ANIMADEX_KEYSTORE_PASSWORD` avec le mot de passe (`gh secret set <NOM> -R damienburglin-cyber/Animadex-app`,
   valeur saisie à l'invite ou passée sur l'entrée standard).
4. Supprimer la copie locale hors coffre ; ne jamais la commiter.

## Le pont

Seules les pages servies comme artefacts claude.ai (`https://*.frame.claudeusercontent.com`) voient
`window.AnimadexAppMsg`. La page envoie du JSON `{id, cmd, ...}` ; l'app répond `{id, ok, ...}`.

- `hello` : version de l'app et liste des commandes.
- `http` (GET, réponse texte) et `image` (binaire en base64, 8 Mo au plus) : `https://` seulement, vers
  `api.inaturalist.org`, `inaturalist-open-data.s3.amazonaws.com`, `static.inaturalist.org`,
  `fr.wikipedia.org`, `www.wikidata.org`, `commons.wikimedia.org`, `upload.wikimedia.org`,
  `nominatim.openstreetmap.org`. Redirections suivies vers ces hôtes seulement, 5 au plus. `User-Agent: Animadex`.
- `pendingPhotos`, `pendingPhoto`, `ackPhotos` : les photos gardées sans réseau, que la page reprend puis acquitte.

Erreurs : `offline`, `timeout`, `host_not_allowed`, `https_only`, `too_large`, `too_many_redirects`,
`bad_request`, `not_found`, `unknown_cmd`.
