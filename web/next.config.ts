import type { NextConfig } from "next";

// The web app is a client-rendered dashboard that talks to the Spring Boot API.
// `output: "standalone"` produces a minimal server bundle for the Docker image.
const nextConfig: NextConfig = {
  output: "standalone",
  poweredByHeader: false,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
};

export default nextConfig;
