// Bundled image assets resolve to a Metro asset id at runtime (number).

declare module '*.png' {
  const asset: number;
  export default asset;
}
