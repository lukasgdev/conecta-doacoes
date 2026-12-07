import { clsx } from "clsx";
import { twMerge } from "tailwind-merge";

export function combinarClasses(...valores) {
  return twMerge(clsx(valores));
}