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
so any function that GCC fails to inline near the end of the unit can produce an
out-of-range call.

## What we learned (2026-11-28)

- `arm11/report_branch_range.py` maps each assembler error to the generated
  function and instruction; use it instead of guessing.
- The usual culprits are `static inline` runtime helpers in the generated
  headers (`teavm_gc_writeBarrier`, `teavm_instanceof`, `teavm_checkcast`,
  `teavm_checkBounds`). Verify the `always_inline` pass covers **indented**
  definitions inside `#if` blocks; an anchored `^static inline` pattern misses
  them.
- `-mlong-calls` does not convert calls to functions defined in the same
  translation unit that GCC treats as local, and it does not remove direct
  calls to out-of-line copies of `static inline` helpers.
- Splitting the generated unit, building it as ARM, or using
  `-ffunction-sections` all make the assembler pass, but the resulting ROM
  crashes at `PC=0` with the stack pointer at the top of the stack in the
  offline, campaign and audio Azahar replays. The stock single-unit Thumb layout
  is required for the current stack budget; do not switch it without a full
  replay pass.
- The merged campaign research-tree UI pushed the unit past the range. Reverting
  that merge restored the build. A future re-land needs a smaller generated
  footprint (split the Java entry methods before they grow, or move large UI
  code behind separate entry points), not a compiler flag change.

## Practical rules

1. Keep new Java entry methods small; a 30k-line generated C function is already
   over the Thumb-1 budget.
2. Prefer extracting helpers in Java over relying on GCC inlining.
3. Run `./dev.sh emu-test` (or the grouped offline replay) after any change to
   `arm11/build.sh` codegen flags.
4. If `branch out of range` appears, read
   `UPSTREAM_BRANCH_RANGE line=... function=... insn=...` from the failed log
   first.
