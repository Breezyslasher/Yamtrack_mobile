import Foundation

// Responses for the extended endpoints (cast, people, providers, artwork,
// lists, statistics). Fields are optional: servers without the fork's
// extensions don't send them.

/// How long to beat a game, in seconds (IGDB).
struct TimeToBeat: Decodable, Hashable {
    let hastily: Double?
    let normally: Double?
    let completely: Double?

    var isEmpty: Bool { hastily == nil && normally == nil && completely == nil }
}

/// A list holding the item, from a media's `lists` field.
struct ListMembership: Decodable, Hashable {
    let listId: Int?
}

struct CastMember: Decodable, Identifiable, Hashable {
    let personId: Int?
    let name: String?
    let character: String?
    let image: String?
    let order: Int?

    var id: String { "\(personId ?? 0)-\(character ?? "")-\(name ?? "")" }
}

/// GET /api/v1/people/{source}/{person_id}/
struct Person: Decodable {
    let name: String?
    let image: String?
    let biography: String?
    let birthday: String?
    let deathday: String?
    let placeOfBirth: String?
    let knownForDepartment: String?
}

/// A movie or TV show a person is known for.
struct KnownFor: Decodable, Identifiable, Hashable {
    let mediaId: String
    let source: String
    let mediaType: String
    let title: String?
    let image: String?
    let character: String?
    let jobs: [String]
    let releaseDate: String?

    var id: String { "\(mediaType)/\(source)/\(mediaId)" }
    var type: MediaType? { MediaType(rawValue: mediaType) }

    enum CodingKeys: String, CodingKey { case mediaId, source, mediaType, title, image, character, jobs, releaseDate }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        mediaId = c.flexibleString(.mediaId) ?? ""
        source = (try? c.decode(String.self, forKey: .source)) ?? ""
        mediaType = (try? c.decode(String.self, forKey: .mediaType)) ?? ""
        title = try? c.decodeIfPresent(String.self, forKey: .title)
        image = try? c.decodeIfPresent(String.self, forKey: .image)
        character = try? c.decodeIfPresent(String.self, forKey: .character)
        jobs = (try? c.decodeIfPresent([String].self, forKey: .jobs)) ?? []
        releaseDate = try? c.decodeIfPresent(String.self, forKey: .releaseDate)
    }
}

/// A streaming, rent or buy service. `link`, prices and their quality come
/// from JustWatch when the server enables it.
struct WatchProvider: Decodable, Identifiable, Hashable {
    let providerId: Int?
    let providerName: String?
    let image: String?
    let link: String?
    let buyPrice: String?
    let rentPrice: String?
    let buyQuality: String?
    let rentQuality: String?

    var id: String { "\(providerId ?? 0)-\(providerName ?? "")" }
}

/// GET .../providers/ — services for the server's region.
struct WatchProviders: Decodable {
    let region: String?
    /// TMDB's region-wide "where to watch" page.
    let link: String?
    let noCharge: [WatchProvider]?
    let paid: [WatchProvider]?
}

struct MediaImage: Decodable, Identifiable, Hashable {
    let image: String?
    let original: String?

    var id: String { image ?? original ?? UUID().uuidString }
    var url: String? { image ?? original }
}

/// GET .../images/
struct MediaImages: Decodable {
    let posters: [MediaImage]?
    let backdrops: [MediaImage]?
    let screenshots: [MediaImage]?
}

/// GET/PUT/DELETE .../cover/ — the server-wide custom cover.
struct Cover: Decodable {
    let image: String?
    let customImage: String?
}

struct CoverUpdate: Encodable {
    let image: String
}

/// A user's custom list. `items` is only sent by the list detail endpoint.
struct CustomList: Decodable, Identifiable, Hashable {
    let id: Int
    let name: String
    let description: String?
    let itemsCount: Int?

    static func == (a: CustomList, b: CustomList) -> Bool { a.id == b.id }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

struct CustomListDetail: Decodable {
    let id: Int
    let name: String
    let items: Paginated<MediaItem>?
}

struct NewList: Encodable {
    let name: String
    let description: String?
}

/// GET /api/v1/statistics/ — only the per-status counts are shown.
struct UserStats: Decodable {
    struct Dataset: Decodable {
        let label: String?
        let total: Int?
    }
    struct StatusDistribution: Decodable {
        let datasets: [Dataset]?
    }

    let statusDistribution: StatusDistribution?

    func count(_ status: MediaStatus) -> Int {
        let wanted = status.name.lowercased()
        return statusDistribution?.datasets?
            .first { ($0.label ?? "").lowercased() == wanted }?.total ?? 0
    }

    var total: Int { statusDistribution?.datasets?.reduce(0) { $0 + ($1.total ?? 0) } ?? 0 }
}

/// GET .../{season}/{episode}/ — only the fields the episode list shows.
struct EpisodeDetail: Decodable {
    let title: String?
    let synopsis: String?
    let details: [String: JSONValue]

    enum CodingKeys: String, CodingKey { case title, synopsis, details }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        title = try? c.decodeIfPresent(String.self, forKey: .title)
        synopsis = try? c.decodeIfPresent(String.self, forKey: .synopsis)
        details = (try? c.decodeIfPresent([String: JSONValue].self, forKey: .details)) ?? [:]
    }
}

/// GET /api/v1/media/{type}/{source}/{id}/ratings/: the title's ratings on
/// other sites (Rotten Tomatoes, IMDb, Metacritic, Letterboxd…) from MDBList.
/// `enabled` is false when the server has no MDBList key; show `attribution`,
/// linked to `attributionUrl`, with the ratings.
struct MediaRatings: Decodable {
    let enabled: Bool
    let ratings: [MediaRating]
    let attribution: String?
    let attributionUrl: String?

    enum CodingKeys: String, CodingKey { case enabled, ratings, attribution, attributionUrl }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        enabled = (try? c.decodeIfPresent(Bool.self, forKey: .enabled)) ?? false
        ratings = (try? c.decodeIfPresent([MediaRating].self, forKey: .ratings)) ?? []
        attribution = try? c.decodeIfPresent(String.self, forKey: .attribution)
        attributionUrl = try? c.decodeIfPresent(String.self, forKey: .attributionUrl)
    }
}

/// A site MDBList rates on: `key` as the server sends it, `name` to show.
struct RatingSource: Identifiable {
    let key: String
    let name: String
    var id: String { key }
}

/// The sites MDBList rates on, in settings order.
let ratingSources: [RatingSource] = [
    RatingSource(key: "imdb", name: "IMDb"),
    RatingSource(key: "tomatoes", name: "Tomatometer"),
    RatingSource(key: "popcorn", name: "Popcornmeter"),
    RatingSource(key: "metacritic", name: "Metacritic"),
    RatingSource(key: "metacriticuser", name: "Metacritic User"),
    RatingSource(key: "letterboxd", name: "Letterboxd"),
    RatingSource(key: "trakt", name: "Trakt"),
    RatingSource(key: "tmdb", name: "TMDB"),
    RatingSource(key: "rogerebert", name: "Roger Ebert"),
    RatingSource(key: "myanimelist", name: "MyAnimeList"),
]

/// Key for the rating sites the user turned off, comma-separated. Stored as
/// hidden rather than shown, so sites added later appear until turned off.
let hiddenRatingSourcesKey = "hiddenRatingSources"

func hiddenRatingSources(_ stored: String) -> Set<String> {
    Set(stored.split(separator: ",").map(String.init))
}

/// One site's rating: `value` on the site's own scale, `score` out of 100.
struct MediaRating: Decodable, Hashable {
    let source: String?
    let name: String?
    let value: Double?
    let score: Double?
    let url: String?

    /// The name to show: the app's own for sites it knows (Rotten Tomatoes'
    /// scores are the Tomatometer and the Popcornmeter), else the server's.
    var displayName: String {
        ratingSources.first { $0.key == source }?.name ?? name ?? source ?? ""
    }

    /// The rating as its site shows it ("8.7/10", "83%", "4.2/5", "73"),
    /// or nil when there is none.
    var display: String? {
        func whole(_ v: Double) -> String { String(Int(v.rounded())) }
        func decimal(_ v: Double) -> String {
            let text = String(format: "%.1f", v)
            return text.hasSuffix(".0") ? String(text.dropLast(2)) : text
        }
        switch source {
        case "tomatoes", "popcorn", "trakt", "tmdb": return (value ?? score).map { "\(whole($0))%" }
        case "metacritic": return (value ?? score).map(whole)
        case "imdb", "metacriticuser", "myanimelist": return value.map { "\(decimal($0))/10" }
        case "letterboxd": return value.map { "\(decimal($0))/5" }
        case "rogerebert": return value.map { "\(decimal($0))/4" }
        // A site the app doesn't know: its 0-100 score reads the same anywhere.
        default: return score.map { "\(whole($0))/100" } ?? value.map(decimal)
        }
    }
}

/// The account preferences the app follows, from GET /api/v1/me/preferences/.
/// Servers that predate them leave them out (nil).
struct AccountPreferences: Decodable {
    /// Price quality of where-to-watch offers: lowest, SD, HD or 4K.
    let watchPriceQuality: String?
    /// MDBList sites whose ratings to show, e.g. tomatoes, popcorn, imdb.
    let ratingSources: [String]?

    enum CodingKeys: String, CodingKey { case watchPriceQuality, ratingSources }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        watchPriceQuality = try? c.decodeIfPresent(String.self, forKey: .watchPriceQuality)
        ratingSources = try? c.decodeIfPresent([String].self, forKey: .ratingSources)
    }
}

/// Body of PATCH /api/v1/me/preferences/: only the fields set are sent.
struct AccountPreferencesUpdate: Encodable {
    var watchPriceQuality: String?
    var ratingSources: [String]?
}

/// Which sites' ratings to show: the account's choice (`serverSources`) when
/// the server has it, else this phone's setting (the sites turned off here).
struct RatingChoice {
    let serverSources: [String]?
    let hiddenLocally: Set<String>

    /// Whether the choice is the account's, shared with the web and other apps.
    var fromServer: Bool { serverSources != nil }

    func shows(_ source: String?) -> Bool {
        if let serverSources { return serverSources.contains(source ?? "") }
        return !hiddenLocally.contains(source ?? "")
    }

    /// The one site shown, when only one is; its rating then goes in the header.
    var single: String? {
        if let serverSources { return serverSources.count == 1 ? serverSources[0] : nil }
        let shown = ratingSources.filter { shows($0.key) }
        return shown.count == 1 ? shown[0].key : nil
    }

    /// The account's new list from the known sites ticked, keeping any site
    /// the server has that this app version doesn't list.
    func withKnownTicked(_ ticked: Set<String>) -> [String] {
        let known = ratingSources.map(\.key)
        return (serverSources ?? []).filter { !known.contains($0) } + known.filter { ticked.contains($0) }
    }
}
