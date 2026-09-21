import React from "react";

export default class AppErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = { error: null };
  }

  static getDerivedStateFromError(error) {
    return { error };
  }

  componentDidCatch(error, errorInfo) {
    console.error("CraftersLogin render error", error, errorInfo);
  }

  handleReload = () => {
    window.location.reload();
  };

  render() {
    if (!this.state.error) return this.props.children;

    return (
      <div className="min-h-screen bg-background text-foreground flex items-center justify-center p-6">
        <div className="w-full max-w-md rounded-2xl border border-border bg-card p-5 text-center shadow-xl">
          <h1 className="text-lg font-bold">The app could not load</h1>
          <p className="mt-2 text-sm text-muted-foreground">
            An unexpected error prevented the main menu from rendering.
          </p>
          <p className="mt-3 break-words rounded-lg bg-background p-3 text-left text-xs text-destructive">
            {this.state.error?.message || String(this.state.error)}
          </p>
          <button
            type="button"
            onClick={this.handleReload}
            className="mt-5 rounded-xl bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground"
          >
            Reload app
          </button>
          <details className="mt-3 text-left">
            <summary className="cursor-pointer text-xs text-muted-foreground">Technical details</summary>
            <pre className="mt-2 max-h-32 overflow-auto rounded-lg bg-background p-3 text-[10px] text-destructive">
              {this.state.error?.stack || String(this.state.error)}
            </pre>
          </details>
        </div>
      </div>
    );
  }
}
