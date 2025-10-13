# NSPCC Calculator APK

This project wraps your HTML calculator into an Android WebView app.

## Сборка

- Сборка выполняется в GitHub Actions. Workflow ставит Android SDK, создаёт `local.properties` и собирает Debug APK (артефакт `app-debug.apk`) вместе с логом (`ci_build.log`).
- Если нужно пересоздать Gradle Wrapper, workflow использует установленный в runner системный Gradle — бинарный `gradle-wrapper.jar` не хранится в репозитории.
- Локально откройте проект в **Android Studio**, а перед запуском скопируйте `local.properties.sample` в `local.properties`, прописав путь к своему Android SDK. Остальные бинарные артефакты (APK, логи) не коммитим: они доступны как артефакты GitHub Actions.

## Replace HTML
Put your file at `app/src/main/assets/index.html` (already added).

## Логотип и иконки

- Рабочий PNG-логотип можно загрузить через GitHub в `app/src/main/assets/img/logo-nspcc.png` (кнопка **Upload files** в веб-интерфейсе репозитория).
- После загрузки PNG автоматически появится на заставке и в шапке вместо встроенного SVG-фолбэка.
- Чтобы заменить иконку лаунчера на растровый вариант, добавьте `ic_launcher_foreground.png` в соответствующие каталоги `app/src/main/res/mipmap-*/`. По умолчанию используется векторный ромб на фоне `#0A2512`.

## Примечания по контенту

- **Документы.** Встроенные шаблоны DOCX хранятся прямо в `index.html` как Base64-строки и сохраняются через `Native.docs.saveBase64`. В боевой среде их заменит загрузка из Firebase Storage.
- **Фото.** Превью и полноразмерные варианты генерируются в виде SVG data URI — локальных PNG/JPG в репозитории нет. Реальные фото будут подгружаться из Firebase.
- **Литература.** PDF берутся из Firebase. Если конфигурация не задана, раздел покажет заглушку о временной недоступности.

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
