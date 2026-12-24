package android.service.translation;

import android.app.Service;
import android.content.Intent;
import android.os.CancellationSignal;
import android.os.IBinder;
import android.view.translation.TranslationCapability;
import android.view.translation.TranslationContext;
import android.view.translation.TranslationRequest;
import android.view.translation.TranslationResponse;
import java.util.Set;
import java.util.function.Consumer;

public abstract class TranslationService extends Service {
  @Override
  public final IBinder onBind(Intent intent) {
    throw new UnsupportedOperationException("stub");
  }

  public void onConnected() {}

  public void onDisconnected() {}

  public abstract void onCreateTranslationSession(
      TranslationContext translationContext, int sessionId, Consumer<Boolean> callback);

  public abstract void onFinishTranslationSession(int sessionId);

  public abstract void onTranslationRequest(
      TranslationRequest request,
      int sessionId,
      CancellationSignal cancellationSignal,
      Consumer<TranslationResponse> callback);

  public abstract void onTranslationCapabilitiesRequest(
      int sourceFormat, int targetFormat, Consumer<Set<TranslationCapability>> callback);
}
