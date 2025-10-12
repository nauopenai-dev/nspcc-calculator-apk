# NSPCC Calculator APK

This project wraps your HTML calculator into an Android WebView app and добавляет витрину каталога/админку, синхронизируемую через Firebase.

## Build locally (Android Studio)
1. Open this folder in **Android Studio**.
2. Let it sync Gradle. (SDK 35 target; JDK 17)
3. Run ▶ to install *app* on a device/emulator.

## Build on GitHub Actions
1. Push this project to a GitHub repo.
2. The provided workflow `.github/workflows/android.yml` builds a Debug APK.
3. Download the artifact from the Actions run.

## Replace HTML
Put your file at `app/src/main/assets/index.html` (already added).

## Новые возможности

* В `index.html` добавлены бургер-меню и экранные разделы **Литература**, **Документы**, **Фото**, **Контакты**, а также админ-панель «Меню».
* На стороне Android реализованы `PdfActivity`, `ImageViewerActivity`, файловый кэш и мост `JsBridge`, который обрабатывает `Native.files/admin/auth` вызовы из WebView.
* Все загруженные файлы складываются в Firebase Storage (путь `uploads/{sectionId}/{fileId}`), метаданные — в Firestore (`sections/{id}` + подколлекции `files`).
* Кэш нативного слоя использует версионность (`filesCache/{sectionId}/{fileId}/v{version}`) и может отдавать файлы внешним приложениям через `FileProvider`.

## Настройка Firebase

1. Создайте проект Firebase и добавьте Android-приложение `com.nspcc.calculator`.
2. Скачайте `google-services.json` и положите его в `app/google-services.json` (файл необходим для сборки).
3. В Firestore создайте коллекцию `sections` с документами вида:
   ```json
   {
     "title": "Литература",
     "type": "literature",
     "order": 1,
     "visible": true,
     "updatedAt": "<timestamp>"
   }
   ```
   и подколлекцию `files` с документами:
   ```json
   {
     "title": "Каталог",
     "summary": "Описание",
     "mime": "application/pdf",
     "url": "https://storage.googleapis.com/...",
     "size": 12345,
     "createdAt": "<timestamp>",
     "version": 1,
     "derivedPdfUrl": "https://storage.googleapis.com/...", // опционально
     "thumbUrl": "https://storage.googleapis.com/..."       // для фото
   }
   ```
4. Заполните документ `contacts` (произвольный ID) с полями `phone`, `email`, `site`, `address` — WebView рендерит их как кликабельные ссылки.

### Правила безопасности (PoC)

Используйте упрощённые правила, пока не внедрите полноценную авторизацию:

**Firestore**
```
service cloud.firestore {
  match /databases/{database}/documents {
    match /{document=**} {
      allow read: if true;
      allow write: if request.auth != null;
    }
  }
}
```

**Storage**
```
service firebase.storage {
  match /b/{bucket}/o {
    match /{allPaths=**} {
      allow read: if true;
      allow write: if request.auth != null;
    }
  }
}
```

## Настройка WebView ↔ Native

* В `index.html` используется объект `window.menuConfig` (см. начало файла) для задания `firebase`, `admin.pin`, `files.maxSizeMb`, `pagination.pageSize`.
* `Native.configure(JSON.stringify({adminPin:"1234"}))` передаёт PIN в нативный слой. При переходе на `#/admin` WebView запрашивает PIN и обращается к `Native.auth.login(pin)`.
* `Native.files.open(payload)` принимает JSON `{sectionId,fileId,mime,url,derivedPdfUrl?,title,version}` и открывает файл встроенно (PDF/IMG) либо через внешнее приложение (DOC/DOCX).
* `Native.admin.upload(sectionId,title,summary,accept)` инициирует выбор файла и загрузку в Storage. После завершения `JsBridge` вызывает `window.__nativeUploadCompleted(payload)`.

## Кэш

`FileCache` сохраняет файлы в `filesCache/{sectionId}/{fileId}/v{version}`. При обновлении файла увеличивайте поле `version` в Firestore — клиенты скачивают новую версию автоматически. Папку кэша можно очистить через настройки приложения Android.
