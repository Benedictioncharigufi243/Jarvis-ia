import React, { useState } from "react";
import { Download, Smartphone, WifiOff } from "lucide-react";
import { useOnlineStatus, usePWAInstall } from "../hooks/usePWAInstall";

export function PWAInstallButton() {
  const { isInstallable, isInstalled, isIOS, install } = usePWAInstall();
  const [showGuide, setShowGuide] = useState(false);

  if (isInstalled) {
    return null;
  }

  if (isInstallable) {
    return (
      <button
        type="button"
        className="pwa-install-btn"
        onClick={() => {
          void install();
        }}
        title="Installer JARVIS sur ton appareil"
      >
        <Download size={14} />
        <span>Installer l'app</span>
      </button>
    );
  }

  return (
    <>
      <button
        type="button"
        className="pwa-install-btn secondary"
        onClick={() => setShowGuide(true)}
        title="Installer JARVIS sur l'écran d'accueil"
      >
        <Smartphone size={14} />
        <span>Installer</span>
      </button>

      {showGuide && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card">
            <h3>Installer JARVIS sur ton appareil</h3>
            {isIOS ? (
              <p>
                1. Appuie sur le bouton <strong>Partager</strong> dans Safari.
                <br />
                2. Fais défiler et appuie sur{" "}
                <strong>Sur l'écran d'accueil</strong>.
              </p>
            ) : (
              <p>
                Ouvre le menu de ton navigateur (⋮ en haut à droite sur Chrome
                Android) puis sélectionne{" "}
                <strong>Installer l'application</strong> ou{" "}
                <strong>Ajouter à l'écran d'accueil</strong>.
              </p>
            )}
            <button
              type="button"
              className="primary-btn"
              onClick={() => setShowGuide(false)}
            >
              Compris
            </button>
          </div>
        </div>
      )}
    </>
  );
}

export function OfflineIndicator() {
  const isOnline = useOnlineStatus();

  if (isOnline) {
    return null;
  }

  return (
    <div className="offline-pill" role="status">
      <WifiOff size={13} />
      <span>Hors ligne — données en cache</span>
    </div>
  );
}
