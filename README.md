# NSPCC Calculator APK

This project wraps your HTML calculator into an Android WebView app.

## Build locally (Android Studio)
1. Open this folder in **Android Studio**.
2. Let it sync Gradle. (SDK 35 target; JDK 17)
3. Run ▶ to install *app* on a device/emulator.
   > **Note:** the repository omits `gradle/wrapper/gradle-wrapper.jar`. Use a locally installed Gradle or restore the wrapper before invoking command-line builds.

## Build on GitHub Actions
1. Push this project to a GitHub repo.
2. The provided workflow `.github/workflows/android.yml` builds a Debug APK.
3. Download the artifact from the Actions run.

## Replace HTML
Put your file at `app/src/main/assets/index.html` (already added).

## Примечание по документам
Временные шаблоны DOCX встроены прямо в `index.html` как Base64-строки, чтобы в репозитории не было бинарных файлов. В рабочем окружении файлы можно будет подменить загрузкой из хранилища или админ-панели.

## Firebase (Firestore + Storage)

Для экранов «Литература», «Документы», «Фото» и «Контакты» данные загружаются из Firebase через Web SDK. Перед сборкой заполните конфиг в `app/src/main/assets/index.html` (глобальный `window.cfg.firebase`):

```html
window.cfg.firebase = {
  apiKey: "...",
  authDomain: "PROJECT.firebaseapp.com",
  projectId: "PROJECT",
  storageBucket: "PROJECT.appspot.com",
  appId: "..."
};
```

### Структура коллекций Firestore

```
literature (collection)
  └── {docId}
        title: string
        summary: string
        fileUrl / filePath
        mime: "application/pdf"
        createdAt: timestamp
        version / size (optional)

documents (collection)
  └── {docId}
        title, summary
        docUrl / docPath (DOC/DOCX)
        mime (например, application/vnd.openxmlformats-officedocument.wordprocessingml.document)
        derivedPdfUrl / derivedPdfPath (опционально)
        createdAt, version (опционально)

photos (collection)
  └── {docId}
        title, summary
        thumbUrl / thumbPath
        fullUrl / fullPath
        createdAt, version (опционально)

settings (collection)
  └── contacts (document)
        company, address
        phones: [{ label, number }]
        emails: [{ label, email }]
        websites: [{ label, url }]
        messengers: [{ label, url }]
        hours: [string]
        map: { label, url }
```

### Firebase Storage

Файлы лежат в `uploads/literature/{id}.pdf`, `uploads/photos/{id}_thumb.jpg`, `uploads/photos/{id}.jpg`, `uploads/documents/{id}.docx`. В документах можно хранить прямой download URL (`fileUrl`, `thumbUrl`, `fullUrl`, `docUrl`, `derivedPdfUrl`) или путь в бакете (`filePath`, `thumbPath`, `fullPath`, `docPath`, `derivedPdfPath`). В интерфейсе путь автоматически конвертируется в download URL через `getDownloadURL`.

### Настройка админ-панели (Firebase Authentication)

1. В консоли Firebase откройте раздел **Authentication → Sign-in method** и включите провайдер **Email/Password**.
2. Создайте пользователя `naucards@yandex.ru` и задайте пароль `09090909` (пароль вводится вручную при входе в приложении).
3. В `index.html` заполните объект `window.cfg.firebase` и при необходимости укажите `window.cfg.admin.email = "naucards@yandex.ru"`, чтобы адрес подставлялся в форму входа.
4. Убедитесь, что подключены совместимые скрипты Firebase (`firebase-app-compat.js`, `firebase-auth-compat.js`, и т.д.) — ESM-импорты удалены.
5. Примените правила безопасности Firestore/Storage из шага 7 только для этого пользователя (запись разрешена авторизованному администратору).

### Правила безопасности (для прототипа)

```
// Firestore
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /{document=**} {
      allow read;
      allow write: if false;
    }
  }
}

// Storage
rules_version = '2';
service firebase.storage {
  match /b/{bucket}/o {
    match /{allPaths=**} {
      allow read;
      allow write: if false;
    }
  }
}
```

### Офлайн-кэш файлов

При нажатии «Читать офлайн» (PDF) или «Открыть офлайн» (изображение) файл скачивается в каталог кэша приложения (`cache/filesCache`). Повторное открытие использует локальную копию и доступно без сети. Списки и карточки продолжают работать через Firestore Web SDK; при ошибке сети отображается баннер с предложением повторить попытку.
