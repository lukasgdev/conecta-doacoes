"use client"

import * as React from "react"
import { combinarClasses } from "../../utils.js"
import { Label as RotuloRadix } from "radix-ui"

function Rotulo({
  className: classes,
  ...propriedades
}: React.ComponentProps<typeof RotuloRadix.Root>) {
  return (
    <RotuloRadix.Root
      data-slot="label"
      className={combinarClasses(
        "flex items-center gap-2 text-sm leading-none font-medium select-none group-data-[disabled=true]:pointer-events-none group-data-[disabled=true]:opacity-50 peer-disabled:cursor-not-allowed peer-disabled:opacity-50",
        classes
      )}
      {...propriedades}
    />
  )
}

export { Rotulo }
