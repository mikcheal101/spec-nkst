export default function LoadingSpinner({ size = 24 }: { size?: number }) {
  return (
    <div className="inline-flex items-center justify-center loading-spinner" style={{ width: size, height: size }}>
      <div className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent spinner" />
    </div>
  );
}
