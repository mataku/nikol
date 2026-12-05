APPDIR ?= /Applications
BINDIR ?= $(HOME)/.local/bin

APP := Nikol.app
BUILT_APP := app/build/compose/binaries/main/app/$(APP)

# The installed bundle is removed first: ditto merges into an existing directory, so files a newer build no longer ships would survive.
.PHONY: install
install:
	./gradlew createDistributable
	rm -rf "$(APPDIR)/$(APP)"
	ditto "$(BUILT_APP)" "$(APPDIR)/$(APP)"
	mkdir -p "$(BINDIR)"
	ln -sfn "$(APPDIR)/$(APP)/Contents/app/resources/nikol" "$(BINDIR)/nikol"

# Captures the screenshots in docs/images/; needs pngquant and the Screen Recording permission for the app that runs it.
.PHONY: doc-shots
doc-shots:
	scripts/doc-shots.sh
