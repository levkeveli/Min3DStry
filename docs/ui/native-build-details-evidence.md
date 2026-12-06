# Native Build details and favourites

The [New 3DS Build replay](https://github.com/levkeveli/Min3DStry/actions/runs/47518516732)
used revision `bc9af1634a851e4d974f0df5dcfc391a2f12b828` and ROM SHA-256
`42431E18DE5FD772E3D2CAEA0124F01963B390922CF132C136F50F56B1D1093F`.
On an unmodified Mindustry v160.8 server, X opened the stock Conveyor
details. The replay marked the Conveyor as a favourite, opened Favourites
and used the touch Details control to reopen the same stock recipe. It
then opened the Schematics library. The replay checked that none of these
actions sent a build plan. Use `tools/verify_native_linked_camera.py --build-only`
with the stock server to reproduce.

![Conveyor Details and the stock Copper requirement on the lower screen](evidence/native-build/recipe-details.png)

The host fixture sends a press followed by held stylus frames over the
favourite row and Place preview. Only the press changes the favourite,
and dragging the existing contact keeps the details panel open.
