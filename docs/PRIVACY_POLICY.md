# Baytna privacy policy

_Last updated: 26 November 2026_

Baytna is a household budgeting app. This page explains what it stores and where.

## Without sync (the default)

Everything you enter (accounts, transactions, budgets, goals, recurring items, names) is stored only on your phone. Nothing is sent anywhere. Backup and CSV files are saved where you choose and only leave the phone if you move them.

## With sync turned on

If you turn on sync, Baytna uses Google Firebase:

- **Firebase Authentication** stores your email address and a password hash so you can sign in.
- **Cloud Firestore** stores your household's data so the members' phones stay in step. Only signed-in members of the household can read or change it; security rules enforce this on the server.

Data is encrypted in transit. Google processes it as our service provider under the [Firebase terms](https://firebase.google.com/terms/data-processing-terms). We do not sell or share your data, show ads, or use analytics or tracking.

## Auto-capture of bank and wallet alerts (optional)

If you turn it on, Baytna reads SMS messages and app notifications from CIB, NBE, Banque Misr, QNB, InstaPay and Vodafone Cash to suggest transactions. Messages from other senders and notifications from other apps are ignored and not stored. A matching alert is kept only on your phone, as a draft, until you confirm or dismiss it; its text is then erased. The alert text is never uploaded. Only a transaction you confirm is saved, and with sync on it is uploaded encrypted like any other entry. You can turn this off at any time by removing Baytna's SMS permission or notification access in Android settings.

Receipt photos you attach to a transaction are kept only on your phone, in Baytna's private storage. They are never uploaded, synced to other members or included in backups, and they are deleted when you remove them or uninstall the app. Baytna does not ask for camera permission: photos are taken with your camera app.

## Notifications

Reminders are optional and are worked out on your phone. No push server is involved.

## Deleting your data

- Data on your phone: uninstall the app or clear its storage.
- Cloud data and your account: in the app, **Family → Cloud sync → Delete my cloud account**. Without the app, email the support address listed on the Play Store page from your account's email address and we delete it within 30 days. Details: [Delete your Baytna account](DELETE_ACCOUNT.md).

## Children

Baytna is meant for adults managing a household and is not directed at children.

## Contact

Questions: the support email on the app's Play Store page.
