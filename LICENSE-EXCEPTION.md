# Additional permission under GNU GPL version 3 section 7

Pingogram is licensed under the GNU General Public License, version 3 or (at your option) any later version
([LICENSE](LICENSE)). In addition, as permitted by section 7 of the GNU GPL version 3, the copyright holders of
Pingogram grant the following additional permission:

If you modify Pingogram, or any covered work, by linking or combining it with any of the client libraries for Android
listed here, or a modified version of those libraries, containing parts covered by the terms their publishers set for
them, the licensors of Pingogram grant you additional permission to convey the resulting work:

- Google Play services and Firebase (Maven groups `com.google.android.gms`, `com.google.firebase`)
- Google Play, such as in-app updates (`com.google.android.play`)
- Google Play Billing (`com.android.billingclient`)
- Huawei Mobile Services, such as Push Kit (`com.huawei.hms`, `com.huawei.agconnect`)

The permission includes the libraries they depend on that are published under the same terms.

This permission covers only those libraries. Everything else in a conveyed work, including Pingogram's own code,
remains under the GNU GPL version 3 or later, and its Corresponding Source must be provided as the GPL requires.

You may remove this additional permission from your copy of Pingogram, or from works based on it, as section 7 allows.

Why: these libraries are proprietary. The `gms` build of Pingogram receives notifications through Firebase Cloud
Messaging, and the version on Google Play needs Google's library to offer updates inside the app. Pingogram does not use
Google Play Billing or Huawei Mobile Services today; they are listed so that the permission does not have to change
again if it does. The `foss` build contains none of these libraries (`docs/adr/0004-push-delivery.md`,
`docs/adr/0010-gpl-additional-permission-for-play-services.md`).
