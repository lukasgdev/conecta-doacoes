import * as React from "react"
import { combinarClasses } from "../../utils.js"

function Cartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card"
      className={combinarClasses(
        "flex flex-col gap-6 rounded-xl border bg-card py-6 text-card-foreground shadow-sm",
        classes
      )}
      {...propriedades}
    />
  )
}

function CabecalhoCartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-header"
      className={combinarClasses(
        "@container/card-header grid auto-rows-min grid-rows-[auto_auto] items-start gap-2 px-6 has-data-[slot=card-action]:grid-cols-[1fr_auto] [.border-b]:pb-6",
        classes
      )}
      {...propriedades}
    />
  )
}

function TituloCartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-title"
      className={combinarClasses("leading-none font-semibold", classes)}
      {...propriedades}
    />
  )
}

function DescricaoCartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-description"
      className={combinarClasses("text-sm text-muted-foreground", classes)}
      {...propriedades}
    />
  )
}

function AcaoCartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-action"
      className={combinarClasses(
        "col-start-2 row-span-2 row-start-1 self-start justify-self-end",
        classes
      )}
      {...propriedades}
    />
  )
}

function ConteudoCartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-content"
      className={combinarClasses("px-6", classes)}
      {...propriedades}
    />
  )
}

function RodapeCartao({ className: classes, ...propriedades }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-footer"
      className={combinarClasses("flex items-center px-6 [.border-t]:pt-6", classes)}
      {...propriedades}
    />
  )
}

export {
  Cartao,
  CabecalhoCartao,
  RodapeCartao,
  TituloCartao,
  AcaoCartao,
  DescricaoCartao,
  ConteudoCartao,
}
