# Publishing the website with GitHub Pages

The website in `site/` (the two pages, the stylesheet and the brand mark) is the public home of Picklet and the hosted privacy policy that Play Console asks for. This guide publishes it for free with GitHub Pages. It uses placeholders only: `<owner>` is the GitHub account name and `<repository>` is the name of the new website repository. Replace them on GitHub and in Play Console, never in this repository.

## Facts this relies on

| Fact | Source |
|---|---|
| GitHub Pages is available in **public** repositories on GitHub Free. Publishing from a private repository needs a paid plan | [GitHub's plans](https://docs.github.com/en/get-started/learning-about-github/githubs-plans) |
| A project site is published at `https://<owner>.github.io/<repository>` | [What is GitHub Pages?](https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages) |
| When a GitHub Pages site is visited, GitHub logs and stores the visitor's IP address for security purposes, whether or not the visitor is signed in | [What is GitHub Pages?](https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages), "Data collection" |
| Commits carry an author email address. GitHub's **Keep my email addresses private** setting and the GitHub-provided `noreply` address keep a personal address out of them | [Setting your commit email address](https://docs.github.com/en/account-and-profile/setting-up-and-managing-your-personal-account-on-github/managing-email-preferences/setting-your-commit-email-address) |
| Publishing from a branch is set in **Settings → Pages → Build and deployment → Source → Deploy from a branch** | [Configuring a publishing source](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source-for-your-github-pages-site) |

The site itself sends nothing: it has no JavaScript, no web fonts, no analytics and no remote images, and `tests/site.test.cjs` keeps it that way. The IP logging above is GitHub's, as the host, and applies to every GitHub Pages site. The privacy policy covers the app, not the website.

## Recommended: publish from this repository with GitHub Actions

The app repository is public at `https://github.com/tonyntas/picklet`, so it can publish `site/` itself. `.github/workflows/pages.yml` runs the site and privacy policy tests, then uploads `site/` to GitHub Pages on every push to `main` that touches the site (and on demand from the Actions tab).

1. On GitHub: **Settings → Pages → Build and deployment → Source → GitHub Actions** ([Configuring a publishing source](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source-for-your-github-pages-site)).
2. Push the workflow, or run **Actions → Publish site → Run workflow**.
3. The site is at `https://tonyntas.github.io/picklet/`, and the privacy policy at `https://tonyntas.github.io/picklet/privacy-policy.html`. Enter that address in Play Console.

The separate-repository route below remains an alternative if the app repository is ever made private.

## Alternative: use a separate public repository

Because GitHub Free publishes only from public repositories, create a **separate, small public repository that holds only the files from `site/`**. The app repository can then stay private, and its history (commits, author details, documents and research notes) is never published.

Copy the files, not the history: start the website repository fresh rather than pushing or forking this one.

## Before the first push: keep personal details out of commits

Every commit records an author name and email address, and in a public repository anyone can read them.

1. On GitHub, open **Settings → Emails**, turn on **Keep my email addresses private** and note the `noreply` address it shows. For accounts created after 18 July 2017 it has the form `<ID>+<username>@users.noreply.github.com`; older accounts may have `<username>@users.noreply.github.com` ([email addresses reference](https://docs.github.com/en/account-and-profile/reference/email-addresses-reference#your-noreply-email-address)).
2. In the new website repository on your computer, set that address and a non-personal author name for this repository only:

   ```shell
   git config user.email "<noreply address>"
   git config user.name "<username>"
   ```

3. Check with `git config user.email` and `git config user.name` before committing.

The GitHub account name appears in the site address (`<owner>.github.io`), and a public repository links to the account's profile, which anyone can open: its display name, avatar, bio, location, linked websites and every other public repository and contribution. Before publishing, check that the profile shows nothing personal you do not want next to the app, or create a dedicated GitHub account for the website and use it for every step below.

## Steps

1. On GitHub, create a new **public** repository named `<repository>`, with no README, licence or `.gitignore`, so it starts empty.
2. On your computer, create a folder for it and copy in every file from this repository's `site/` folder, at the top level of the folder. They are the files named in the `git add` command below, and `tests/site.test.cjs` checks that the list matches `site/`.
3. In that folder, run `git init -b main`, then set the commit identity as described [above](#before-the-first-push-keep-personal-details-out-of-commits).
4. Commit and push:

   ```shell
   git add index.html picklet-mark.svg privacy-policy.html style.css
   git commit -m "Publish the Picklet website"
   git remote add origin https://github.com/<owner>/<repository>.git
   git push -u origin main
   ```

5. On GitHub, open the repository's **Settings → Pages**. Under **Build and deployment**, set **Source** to **Deploy from a branch**, choose the **main** branch and the **/ (root)** folder, then **Save**.
6. Wait for the deployment to finish (the Pages settings page shows the address once it is live), then open `https://<owner>.github.io/<repository>/` and `https://<owner>.github.io/<repository>/privacy-policy.html` in a browser that is not signed in to GitHub.
7. In Play Console, enter `https://<owner>.github.io/<repository>/privacy-policy.html` as the privacy policy URL (`<privacy policy URL>` in the Play Console documents). Optionally enter `https://<owner>.github.io/<repository>/` as the website in the store listing ([store-listing.md](store-listing.md#category-and-tags)).

## Updating the site

Edit the files in this repository's `site/` folder first, run `node --test tests/*.test.cjs` (the privacy policy must still match the app's copy), then copy the changed files into the website repository (and delete any file removed from `site/`), commit and push. When a file is added to or removed from `site/`, update the `git add` command above too, or the site test fails. GitHub Pages republishes automatically. When the privacy policy changes, change its effective date in both copies and ship the app's copy in the next release.
