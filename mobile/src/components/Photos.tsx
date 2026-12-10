import { useState } from "react";
import { Image, Linking, Pressable, ScrollView, StyleSheet, Text, View, type ImageStyle } from "react-native";
import { useTheme } from "../lib/theme";
import type { Photo } from "../lib/types";

/** A single external photo (https) that hides itself if it fails to load. */
export function PhotoView({ photo, style }: { photo?: Photo | null; style?: ImageStyle }) {
  const t = useTheme();
  const [broken, setBroken] = useState(false);
  if (!photo || broken) return <View style={[styles.placeholder, { backgroundColor: t.secondary }, style]} accessible={false} />;
  return (
    <Image
      source={{ uri: photo.url }}
      style={[styles.photo, style]}
      resizeMode="cover"
      accessible
      accessibilityLabel={photo.alt}
      onError={() => setBroken(true)}
    />
  );
}

/** Swipeable gallery with the credit and source link of the photo on screen. */
export function PhotoGallery({ photos }: { photos: Photo[] }) {
  const t = useTheme();
  const [i, setI] = useState(0);
  const [w, setW] = useState(0);
  if (!photos.length) return null;
  const current = photos[Math.min(i, photos.length - 1)];
  return (
    <View onLayout={(e) => setW(e.nativeEvent.layout.width)} style={styles.gallery}>
      <ScrollView
        horizontal
        pagingEnabled
        showsHorizontalScrollIndicator={false}
        onMomentumScrollEnd={(e) => w && setI(Math.round(e.nativeEvent.contentOffset.x / w))}
      >
        {photos.map((p) => (
          <PhotoView key={p.url} photo={p} style={{ width: w || 1, height: 210, borderRadius: 18 }} />
        ))}
      </ScrollView>
      {photos.length > 1 && (
        <View style={styles.dots}>
          {photos.map((p, k) => (
            <View key={p.url} style={[styles.dot, { backgroundColor: k === i ? t.accentInk : t.border }]} />
          ))}
        </View>
      )}
      {!!current.credit && (
        <Pressable
          disabled={!current.sourceUrl}
          onPress={() => current.sourceUrl && Linking.openURL(current.sourceUrl)}
          accessibilityRole={current.sourceUrl ? "link" : undefined}
        >
          <Text style={[styles.credit, { color: t.muted }]}>
            Photo: {current.credit}
            {current.sourceUrl ? " · Source ↗" : ""}
          </Text>
        </Pressable>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  photo: { width: "100%", height: 150, borderRadius: 14 },
  placeholder: { width: "100%", height: 150, borderRadius: 14 },
  gallery: { marginBottom: 12 },
  dots: { flexDirection: "row", justifyContent: "center", gap: 6, marginTop: 8 },
  dot: { width: 7, height: 7, borderRadius: 4 },
  credit: { fontSize: 11, marginTop: 6 },
});
