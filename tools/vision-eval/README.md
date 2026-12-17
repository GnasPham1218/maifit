# Vision evaluation set

41 real meals with weighed foods, used to measure how far the photo recognition is from the true grams.

| File | Contents |
|---|---|
| `photo/` | `001.jpg` ... `041.jpg`, not committed |
| `photos.csv` | One row per photo: split, visible utensil, square crop, scale display to hide, original file name |
| `labels.csv` | One row per weighed food: food, preparation, grams, bone included or not |
| `accepted_names.csv` | Other names that also count as right, for example `Cá thu` for `Cá nục` |
| `results/` | Report (`.txt`) and every answer (`.csv`) of each run, not committed |

## Run

From `backend/`, with the database running and `GEMINI_API_KEY` in `.env`:

```bash
# one photo first, to check the setup (6 calls)
./mvnw spring-boot:run -Dspring-boot.run.profiles=vision-eval -Dspring-boot.run.arguments=--app.vision-eval.limit=1
# all dev photos: 28 photos x 2 framings x 3 runs = 168 calls, about 20 minutes
./mvnw spring-boot:run -Dspring-boot.run.profiles=vision-eval
```

Settings are in `backend/src/main/resources/application-vision-eval.yaml`.

## Rules

- `grams` is the cooked food as served, without the bowl.
- `food` uses the name in the `foods` table when it exists. Foods joined by ` + ` were weighed together: only their total is scored.
- `includes_bone = true`: the weight includes bones, so the food name is scored but not the grams.
- An empty `preparation` means the photo does not show it clearly.
- `dev` (28 photos) is for tuning the prompt. `test` (13 photos) is only for the final number: after tuning on its result, new photos are needed.
- Main number: sum of gram errors / sum of true grams. An average of percentages would let a 13 g piece of fish outweigh 320 g of rice.
- `crop_y`: first pixel row of the square a user would frame (its side is the photo width). `mask`: `x y width height` of the scale display, painted black so the model cannot read the answer.

## Known limitations

1. **Large rice portions only.** Every meal has rice, 237-437 g, median 322 g. Always answering "320 g" already scores well, so the report prints that score to beat. Add photos with 100-200 g of rice, and meals without rice.
2. **The scale is in most photos**, and its digits were readable in 10 of them. Take new photos off the scale.
3. **One person, one kitchen, nearly one bowl.** No phở, bún, bánh mì, trays or restaurant plates.
4. **Rice is mostly hidden** under the other foods, so its grams are the hardest to estimate.
5. **21 of 168 rows include bones** and 9 are mixed vegetables, which leaves 138 rows for per-food gram error.
6. **Bowl diameter is unknown** (`diameter_cm` is empty).
