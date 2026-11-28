import type { ReactNode } from "react";

type Props = {
  type?: "info" | "erreur";
  children?: ReactNode;
};

/** Message d information ou d erreur ; n affiche rien s il est vide. */
export default function Message({ type = "info", children }: Props) {
  if (!children) return null;
  return (
    <p className={type === "erreur" ? "message-erreur" : "message-info"} role={type === "erreur" ? "alert" : "status"}>
      {children}
    </p>
  );
}
