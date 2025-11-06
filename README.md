# When to fly

This application is intended to solve a problem I have: finding times to book aircraft/instructors when working towards my PPL.

My flight school uses Private Radar, which does not highlight valid slots where I have:
* A specific aircraft variant free for at least an hour.
* Specific instructors free over the same period, plus 15 minutes on either side.

It does provide an endpoint where I can find unavailable periods for aircraft and instructors.

# Approach

1. Fetch 3 months of bookings of aircraft + instructors. This should not be more than 3 API calls.
2. Transform booked periods into free periods for each.
   * Need to merge overlapping bookings before inverting. 
3. Transform free periods into aircraft-aligned "valid start periods".
   * Aircraft: all non-negative periods `[start, end-60]`
   * Instructors: all non-negative periods `[start + 15, end -15-60]`
4. Transform periods into availability change events: x became available, y became unavailable.
5. Order and scan events, outputting matches where aircraft and instructors are available.
   * Process available events before unavailable - a zero-length period with both aircraft and instructor represents a slot that fits exactly.
