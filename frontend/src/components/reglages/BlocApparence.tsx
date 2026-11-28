import { useState } from "react";
import { Carte } from "../ui";

type Theme = "clair" | "sombre";

const appliquer = (t: Theme) => {
  document.documentElement.setAttribute("data-theme", t);
  localStorage.setItem("tlprice-theme", t);
};

function Vignette({ theme, actif, onChoisir }: { theme: Theme; actif: boolean; onChoisir: () => void }) {
  return (
    <button className={"vignette-theme" + (actif ? " active" : "")} onClick={onChoisir} aria-pressed={actif}>
      <span className={"apercu apercu-" + theme}>
        <span className="apercu-marque">tlprice·</span>
        <span className="apercu-montant">1 234,00 €</span>
      </span>
      <strong>{theme === "sombre" ? "Sombre" : "Clair"}</strong>
    </button>
  );
}

/** Theme clair ou sombre, garde sur l appareil. */
export default function BlocApparence() {
  const [theme, setTheme] = useState<Theme>((localStorage.getItem("tlprice-theme") as Theme) || "sombre");
  const choisir = (t: Theme) => {
    setTheme(t);
    appliquer(t);
  };
  return (
    <Carte titre="Apparence">
      <div className="choix-theme">
        <Vignette theme="sombre" actif={theme === "sombre"} onChoisir={() => choisir("sombre")} />
        <Vignette theme="clair" actif={theme === "clair"} onChoisir={() => choisir("clair")} />
      </div>
    </Carte>
  );
}
