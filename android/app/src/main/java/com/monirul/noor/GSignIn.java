package com.monirul.noor;

import android.os.CancellationSignal;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import org.json.JSONObject;
import java.util.concurrent.Executors;

/** Google sign-in done by Android itself (Google does not allow its sign-in page inside an app's web view).
 *  The ID token is handed to the web app, which signs in to Firebase with it. */
final class GSignIn {
  // Web client ID of the Firebase project noor-7707a (public, not a secret)
  static final String WEB_CLIENT_ID = "735250472929-f7sdop1m39cmcfqmv4m71012iu34a7e9.apps.googleusercontent.com";

  static void start(MainActivity a) { run(a, false); }

  /** first try the "Sign in with Google" screen; if that fails, try the account bottom sheet once */
  private static void run(MainActivity a, boolean second) {
    a.runOnUiThread(() -> {
      try {
        GetCredentialRequest req = second
          ? new GetCredentialRequest.Builder().addCredentialOption(new GetGoogleIdOption.Builder().setServerClientId(WEB_CLIENT_ID).setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build()).build()
          : new GetCredentialRequest.Builder().addCredentialOption(new GetSignInWithGoogleOption.Builder(WEB_CLIENT_ID).build()).build();
        CredentialManager.create(a).getCredentialAsync(a, req, new CancellationSignal(), Executors.newSingleThreadExecutor(),
          new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
            @Override public void onResult(GetCredentialResponse r) {
              Credential c = r.getCredential();
              if (c instanceof CustomCredential && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(c.getType())) {
                try { send(a, "token", GoogleIdTokenCredential.createFrom(c.getData()).getIdToken()); }
                catch (Exception e) { send(a, "err", "parse"); }
              } else send(a, "err", "type");
            }
            @Override public void onError(GetCredentialException e) {
              if (e instanceof GetCredentialCancellationException) { send(a, "err", "cancel"); return; }
              if (!second) { run(a, true); return; }
              send(a, "err", String.valueOf(e.getType()) + ": " + e.getMessage());
            }
          });
      } catch (Exception e) { send(a, "err", "start: " + e.getMessage()); }
    });
  }

  private static void send(MainActivity a, String k, String v) {
    try { JSONObject o = new JSONObject(); o.put(k, v); final String s = o.toString();
      a.runOnUiThread(() -> a.js("window.nativeGoogle&&window.nativeGoogle(" + s + ")")); } catch (Exception ignored) {}
  }
}
