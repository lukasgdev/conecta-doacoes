import { defineConfig } from "vite";
import tailwindcss from "@tailwindcss/vite";

export default defineConfig({
  plugins: [tailwindcss()],
  base: "/frontend/",
  build: {
    rolldownOptions: {
      onLog(nivel, aviso, encaminhar) {
        const arquivo = (aviso.id ?? aviso.loc?.file ?? "").replaceAll("\\", "/");
        if (nivel === "warn" && aviso.code === "MODULE_LEVEL_DIRECTIVE" &&
            aviso.message.includes('directive "use client"') &&
            /(?:^|\/)node_modules\/(?:framer-motion\/|@radix-ui\/|lucide-react\/)/.test(arquivo)) {
          return;
        }
        encaminhar(nivel, aviso);
      },
    },
  },
});
