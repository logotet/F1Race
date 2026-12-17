# Geometry & Utilities

Track geometry math lives in `com.vvasilev.f1race.util`. These helpers convert cubic Bezier
segments into a uniform-speed polyline, map normalized coordinates onto the canvas, and
interpolate positions.

## The coordinate contract

Everything upstream of the canvas works in a **normalized [0,1] × [0,1] space**:
- `Track.points`, `DriverPosition.x/y`, and `TrackSegment`/`TrackPoint` are all in [0,1].
- The **only** place [0,1] → pixels happens is `TrackPathBuilder.normalizedToCanvas`, which
  applies a shared `PADDING`. Both the track path and the driver dots use this same
  transform so they always align.

## `BezierInterpolator` (object)

`util/BezierInterpolator.kt`. Cubic Bezier evaluation with **arc-length parameterization**
so motion appears uniform-speed regardless of control-point spacing. `ARC_LENGTH_SUBDIVISIONS
= 50`.

| Function | Purpose |
|---|---|
| `evaluate(segment, t)` | Standard cubic Bezier point at `t ∈ [0,1]` → `TrackPoint`. |
| `derivative(segment, t)` | First derivative (tangent) at `t`. |
| `buildArcLengthTable(segment)` | Returns a flat `FloatArray` of `[arcLen0, t0, arcLen1, t1, …]` over 50 subdivisions, arc lengths **normalized to [0,1]**. |
| `arcLengthToT(table, arcFraction)` | **Binary-searches** the table to map a normalized arc-length fraction → Bezier `t`, with linear interpolation between table entries. This is what makes movement uniform-speed. |
| `samplePolyline(segments, pointsPerSegment = 12)` | Samples all segments into one polyline (arc-length spaced). Open-ended: the final closing point is omitted — callers close the path. This builds `TrackData.track.points`. |
| `segmentLength(segment)` | Approximate arc length of a segment (sum of 50 chord lengths), in normalized units. |

**Simulation usage:** `SimulationDataSource.initialize` precomputes `segmentLength` and
`buildArcLengthTable` per segment; each tick it advances `segmentProgress` and converts to
`t` via `arcLengthToT`, then to `(x,y)` via `evaluate`.

## `TrackPathBuilder` (object)

`util/TrackPathBuilder.kt`. Owns the shared canvas transform.

- `const val PADDING = 0.05f` — keeps the track off the canvas edges. **Applies to both the
  track path and the driver dots** so they stay on the same transform.
- `normalizedToCanvas(x, y, width, height): Offset` — maps [0,1] into padded canvas space:
  `x * width*(1-2*PADDING) + width*PADDING` (and analogously for `y`).
- `buildPath(points, width, height): Path` — builds a **closed** Compose `Path` from the
  polyline (`moveTo` first point, `lineTo` the rest, `close()`).

> Keep the track and dots on the same transform: `TrackCanvas` builds the path with
> `buildPath` and positions dots with `normalizedToCanvas` — do not introduce a second,
> different transform.

## `PositionInterpolator` (object)

`util/PositionInterpolator.kt`. Offset interpolation helpers (currently standalone utilities;
`TrackCanvas` animates via Compose `Animatable`).

- `lerp(start, end, fraction)` — linear interpolation, `fraction` clamped to [0,1].
- `smoothLerp(start, end, fraction)` — cubic ease-in-out interpolation.
