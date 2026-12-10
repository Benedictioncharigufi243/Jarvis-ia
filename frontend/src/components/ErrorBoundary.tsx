import React from 'react';

interface ErrorBoundaryState {
  hasError: boolean;
  message: string;
}

export class ErrorBoundary extends React.Component<
  { children: React.ReactNode },
  ErrorBoundaryState
> {
  constructor(props: { children: React.ReactNode }) {
    super(props);
    this.state = { hasError: false, message: '' };
  }

  static getDerivedStateFromError(error: Error): ErrorBoundaryState {
    return {
      hasError: true,
      message: error.message || 'Une erreur inattendue est survenue.',
    };
  }

  componentDidCatch(error: Error, info: React.ErrorInfo): void {
    console.error('Application ErrorBoundary:', error, info);
  }

  render() {
    if (this.state.hasError) {
      return (
        <main className="lock-screen">
          <div className="lock-card">
            <div className="eyebrow">SYSTÈME JARVIS · INCIDENT</div>
            <h1>Une erreur est survenue</h1>
            <p>
              L'application a rencontré un problème lors de l'accès aux données sécurisées.
            </p>
            <div className="error-banner">{this.state.message}</div>
            <button
              className="primary-btn"
              type="button"
              onClick={() => window.location.reload()}
            >
              Recharger JARVIS
            </button>
          </div>
        </main>
      );
    }

    return this.props.children;
  }
}
