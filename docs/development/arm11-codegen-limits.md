# ARM11 generated-code limits

Status: **experimental constraint note**. Applies to the pinned TeaVM-generated C
built by `research/upstream-runtime/arm11/build.sh`.

## Symptom

The unified ROM build fails in the assembler with:

```
arm-none-eabi-gcc: branch out of range
```

The failing translation unit is TeaVM's single `all.c`. ARM11 is ARMv6K, so
Thumb direct calls (`bl`) only reach about 4 MiB and Thumb-1 conditional
branches only a few hundred bytes. The generated unit is far larger than 4 MiB,
so a caller that GCC cannot keep close to its target can produce an out-of-range
direct branch or call.

## What we learned (2026-11-28)

- `arm11/report_branch_range.py` maps each assembler error to the generated
  function and instruction; use it instead of guessing.
- The usual culprits are `static inline` runtime helpers in the generated
  headers (`teavm_gc_writeBarrier`, `teavm_instanceof`, `teavm_checkcast`,
  `teavm_checkBounds`). Verify any `always_inline` pass covers **indented**
  definitions inside `#if` blocks; an anchored `^static inline` pattern misses
  them.
- `-mlong-calls` does not convert calls to functions defined in the same
  translation unit that GCC treats as local.
- **#797 (`-ffunction-sections` for `--unified`) is the supported fix.** With
  each generated function in its own section, cross-function calls become
  linker relocations and the linker places veneers where needed. The re-landed
  campaign research tree builds and passes the offline/save, campaign and audio
  Azahar replays with this stock layout
  ([run 46213501005](https://github.com/levkeveli/Min3DStry/actions/runs/46213501005)).
- Do **not** switch the generated unit to ARM mode, split translation units, or
  override inlining/unwind flags without a full replay pass. Those layouts
  assembled but crashed at `PC=0` with the stack pointer at the top of the
  stack in the offline/save, campaign and audio replays (see the reverted
  experiments in #796).
- A 30k-line generated function is already over the practical budget. Split
  large Java entry methods before they grow.

## Practical rules

1. Keep new Java entry methods small; prefer extracted helpers over relying on
   GCC inlining.
2. Use #797's section/veneer layout for the unified build; leave the other modes
   on the single-unit layout.
3. Run the grouped offline replay after any change to `arm11/build.sh` codegen
   flags.
4. If `branch out of range` appears, read
   `UPSTREAM_BRANCH_RANGE line=... function=... insn=...` from the failed log
   first.
