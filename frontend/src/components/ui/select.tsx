"use client"

import * as React from "react"
import { combinarClasses } from "../../utils.js"
import { CheckIcon, ChevronDownIcon, ChevronUpIcon } from "lucide-react"
import { Select as SeletorRadix } from "radix-ui"

function Seletor({
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Root>) {
  return <SeletorRadix.Root data-slot="select" {...propriedades} />
}

function GrupoSeletor({
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Group>) {
  return <SeletorRadix.Group data-slot="select-group" {...propriedades} />
}

function ValorSeletor({
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Value>) {
  return <SeletorRadix.Value data-slot="select-value" {...propriedades} />
}

function AcionadorSeletor({
  className: classes,
  size: tamanho = "default",
  children: conteudo,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Trigger> & {
  size?: "sm" | "default"
}) {
  return (
    <SeletorRadix.Trigger
      data-slot="select-trigger"
      data-size={tamanho}
      className={combinarClasses(
        "flex w-fit items-center justify-between gap-2 rounded-md border border-input bg-transparent px-3 py-2 text-sm whitespace-nowrap shadow-xs transition-[color,box-shadow] outline-none focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:cursor-not-allowed disabled:opacity-50 aria-invalid:border-destructive aria-invalid:ring-destructive/20 data-[placeholder]:text-muted-foreground data-[size=default]:h-9 data-[size=sm]:h-8 *:data-[slot=select-value]:line-clamp-1 *:data-[slot=select-value]:flex *:data-[slot=select-value]:items-center *:data-[slot=select-value]:gap-2 dark:bg-input/30 dark:hover:bg-input/50 dark:aria-invalid:ring-destructive/40 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4 [&_svg:not([class*='text-'])]:text-muted-foreground",
        classes
      )}
      {...propriedades}
    >
      {conteudo}
      <SeletorRadix.Icon asChild>
        <ChevronDownIcon className="size-4 opacity-50" />
      </SeletorRadix.Icon>
    </SeletorRadix.Trigger>
  )
}

function ConteudoSeletor({
  className: classes,
  children: conteudo,
  position: posicao = "item-aligned",
  align: alinhamento = "center",
  mostrarBotoesRolagem = true,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Content> & { mostrarBotoesRolagem?: boolean }) {
  return (
    <SeletorRadix.Portal>
      <SeletorRadix.Content
        data-slot="select-content"
        className={combinarClasses(
          "relative z-50 max-h-(--radix-select-content-available-height) min-w-[8rem] origin-(--radix-select-content-transform-origin) overflow-x-hidden overflow-y-auto rounded-md border bg-popover text-popover-foreground shadow-md data-[side=bottom]:slide-in-from-top-2 data-[side=left]:slide-in-from-right-2 data-[side=right]:slide-in-from-left-2 data-[side=top]:slide-in-from-bottom-2 data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=closed]:zoom-out-95 data-[state=open]:animate-in data-[state=open]:fade-in-0 data-[state=open]:zoom-in-95",
          posicao === "popper" &&
            "data-[side=bottom]:translate-y-1 data-[side=left]:-translate-x-1 data-[side=right]:translate-x-1 data-[side=top]:-translate-y-1",
          classes
        )}
        position={posicao}
        align={alinhamento}
        {...propriedades}
      >
        {mostrarBotoesRolagem && <BotaoRolarParaCima />}
        <SeletorRadix.Viewport
          className={combinarClasses(
            "p-1",
            posicao === "popper" &&
              "h-[var(--radix-select-trigger-height)] w-full min-w-[var(--radix-select-trigger-width)] scroll-my-1"
          )}
        >
          {conteudo}
        </SeletorRadix.Viewport>
        {mostrarBotoesRolagem && <BotaoRolarParaBaixo />}
      </SeletorRadix.Content>
    </SeletorRadix.Portal>
  )
}

function RotuloSeletor({
  className: classes,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Label>) {
  return (
    <SeletorRadix.Label
      data-slot="select-label"
      className={combinarClasses("px-2 py-1.5 text-xs text-muted-foreground", classes)}
      {...propriedades}
    />
  )
}

function ItemSeletor({
  className: classes,
  children: conteudo,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Item>) {
  return (
    <SeletorRadix.Item
      data-slot="select-item"
      className={combinarClasses(
        "relative flex w-full cursor-default items-center gap-2 rounded-sm py-1.5 pr-8 pl-2 text-sm outline-hidden select-none focus:bg-accent focus:text-accent-foreground data-[disabled]:pointer-events-none data-[disabled]:opacity-50 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4 [&_svg:not([class*='text-'])]:text-muted-foreground *:[span]:last:flex *:[span]:last:items-center *:[span]:last:gap-2",
        classes
      )}
      {...propriedades}
    >
      <span
        data-slot="select-item-indicator"
        className="absolute right-2 flex size-3.5 items-center justify-center"
      >
        <SeletorRadix.ItemIndicator>
          <CheckIcon className="size-4" />
        </SeletorRadix.ItemIndicator>
      </span>
      <SeletorRadix.ItemText>{conteudo}</SeletorRadix.ItemText>
    </SeletorRadix.Item>
  )
}

function SeparadorSeletor({
  className: classes,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.Separator>) {
  return (
    <SeletorRadix.Separator
      data-slot="select-separator"
      className={combinarClasses("pointer-events-none -mx-1 my-1 h-px bg-border", classes)}
      {...propriedades}
    />
  )
}

function BotaoRolarParaCima({
  className: classes,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.ScrollUpButton>) {
  return (
    <SeletorRadix.ScrollUpButton
      data-slot="select-scroll-up-button"
      className={combinarClasses(
        "flex cursor-default items-center justify-center py-1",
        classes
      )}
      {...propriedades}
    >
      <ChevronUpIcon className="size-4" />
    </SeletorRadix.ScrollUpButton>
  )
}

function BotaoRolarParaBaixo({
  className: classes,
  ...propriedades
}: React.ComponentProps<typeof SeletorRadix.ScrollDownButton>) {
  return (
    <SeletorRadix.ScrollDownButton
      data-slot="select-scroll-down-button"
      className={combinarClasses(
        "flex cursor-default items-center justify-center py-1",
        classes
      )}
      {...propriedades}
    >
      <ChevronDownIcon className="size-4" />
    </SeletorRadix.ScrollDownButton>
  )
}

export {
  Seletor,
  ConteudoSeletor,
  GrupoSeletor,
  ItemSeletor,
  RotuloSeletor,
  BotaoRolarParaBaixo,
  BotaoRolarParaCima,
  SeparadorSeletor,
  AcionadorSeletor,
  ValorSeletor,
}
