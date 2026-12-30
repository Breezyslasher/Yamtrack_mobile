import SwiftUI

/// Key for the "hide unwatched episode details" setting (spoiler shield).
let hideUnwatchedEpisodeInfoKey = "hideUnwatchedEpisodeInfo"

struct SettingsView: View {
    @Environment(AppState.self) private var appState
    @AppStorage(hideUnwatchedEpisodeInfoKey) private var hideUnwatchedEpisodeInfo = false
    @State private var confirmLogout = false
    @State private var saveError: String?

    /// The account's price qualities, as the server names them, and their labels.
    private static let priceQualities: [(key: String, label: String)] = [
        ("lowest", "Lowest price"), ("SD", "SD"), ("HD", "HD"), ("4K", "4K"),
    ]

    private func priceQualityBinding(_ current: String) -> Binding<String> {
        Binding(
            get: { current },
            set: { quality in
                Task {
                    do {
                        try await appState.saveAccountPreferences(AccountPreferencesUpdate(watchPriceQuality: quality))
                    } catch {
                        saveError = "Couldn't save: \(error.localizedDescription)"
                    }
                }
            }
        )
    }

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
    }

    var body: some View {
        Form {
            Section {
                NavigationLink { ListsView() } label: { Label("Lists", systemImage: "list.bullet") }
                NavigationLink { StatisticsView() } label: { Label("Statistics", systemImage: "chart.bar") }
            }
            Section {
                NavigationLink { RatingSourcesView() } label: {
                    Label("Ratings to show", systemImage: "star.leadinghalf.filled")
                }
                if let quality = appState.accountPreferences?.watchPriceQuality {
                    Picker(selection: priceQualityBinding(quality)) {
                        ForEach(Self.priceQualities.indices, id: \.self) { index in
                            Text(Self.priceQualities[index].label).tag(Self.priceQualities[index].key)
                        }
                    } label: {
                        Label("Where-to-watch prices", systemImage: "tag")
                    }
                }
            } footer: {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Ratings from other sites, on movies, shows and anime, when your server has MDBList.")
                    Link("Ratings data via MDBList", destination: URL(string: "https://mdblist.com")!)
                }
            }
            Section {
                Toggle("Hide unwatched episode details", isOn: $hideUnwatchedEpisodeInfo)
            } footer: {
                Text("Hides the name, image and description of episodes you haven't watched yet.")
            }
            Section("Server") {
                Text(appState.serverURL).textSelection(.enabled)
                Button("Log out", role: .destructive) { confirmLogout = true }
            }
            Section {
                LabeledContent("Version", value: version)
                Link("Privacy policy",
                     destination: URL(string: "https://github.com/Breezyslasher/Yamtrack_mobile/blob/main/PRIVACY.md")!)
                Link("Source and issues",
                     destination: URL(string: "https://github.com/Breezyslasher/Yamtrack_mobile")!)
            } footer: {
                Text("Yamtrack Unofficial is not affiliated with the Yamtrack project.")
            }
        }
        .navigationTitle("Settings")
        // The account's preferences, so these settings match the web.
        .task { await appState.loadAccountPreferences(refresh: true) }
        .alert(saveError ?? "", isPresented: Binding(get: { saveError != nil }, set: { if !$0 { saveError = nil } })) {
            Button("OK", role: .cancel) {}
        }
        .confirmationDialog("Log out of \(appState.serverURL)?", isPresented: $confirmLogout,
                            titleVisibility: .visible) {
            Button("Log out", role: .destructive) { appState.logout() }
        }
    }
}

/// Tracked items by status, across all media types and all time.
struct StatisticsView: View {
    @Environment(AppState.self) private var appState
    @State private var stats: UserStats?
    @State private var error: String?

    var body: some View {
        Group {
            if let stats {
                Form {
                    LabeledContent("Total", value: "\(stats.total)")
                    ForEach(MediaStatus.allCases) { status in
                        LabeledContent(status.name, value: "\(stats.count(status))")
                    }
                }
            } else if let error {
                ContentUnavailableView("Couldn't load statistics", systemImage: "chart.bar",
                                       description: Text(error))
            } else {
                ProgressView()
            }
        }
        .navigationTitle("Statistics")
        .task {
            do {
                stats = try await appState.client?.statistics()
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

/// Turn each site's ratings on or off on title pages: on the account when the
/// server has the preference (shared with the web), else on this phone.
struct RatingSourcesView: View {
    @Environment(AppState.self) private var appState
    @AppStorage(hiddenRatingSourcesKey) private var hiddenStored = ""
    @State private var saveError: String?

    private var choice: RatingChoice {
        RatingChoice(serverSources: appState.accountPreferences?.ratingSources,
                     hiddenLocally: hiddenRatingSources(hiddenStored))
    }

    var body: some View {
        Form {
            Section {
                ForEach(ratingSources) { source in
                    Toggle(source.name, isOn: binding(for: source.key))
                }
            } footer: {
                Text(choice.fromServer
                     ? "Saved to your account, so the web shows the same ones."
                     : "Sites MDBList adds later are shown until you turn them off.")
            }
        }
        .navigationTitle("Ratings to show")
        .alert(saveError ?? "", isPresented: Binding(get: { saveError != nil }, set: { if !$0 { saveError = nil } })) {
            Button("OK", role: .cancel) {}
        }
    }

    private func binding(for key: String) -> Binding<Bool> {
        Binding(
            get: { choice.shows(key) },
            set: { shown in
                let current = choice
                if current.fromServer {
                    var ticked = Set(ratingSources.map(\.key).filter { current.shows($0) })
                    if shown { ticked.insert(key) } else { ticked.remove(key) }
                    let update = AccountPreferencesUpdate(ratingSources: current.withKnownTicked(ticked))
                    Task {
                        do {
                            try await appState.saveAccountPreferences(update)
                        } catch {
                            saveError = "Couldn't save: \(error.localizedDescription)"
                        }
                    }
                } else {
                    var hidden = hiddenRatingSources(hiddenStored)
                    if shown { hidden.remove(key) } else { hidden.insert(key) }
                    hiddenStored = hidden.sorted().joined(separator: ",")
                }
            }
        )
    }
}
