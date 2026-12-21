package vn.lobie.universemusic.ui.navigation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import vn.lobie.universemusic.R
import vn.lobie.universemusic.ui.icons.home
import vn.lobie.universemusic.ui.icons.search

@Composable
fun BottomNavigationBar(
    modifier: Modifier = Modifier,
    currentTab: NavKey?,
    onTabSelected: (NavKey) -> Unit
) {
    val containerWidthDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp()
    }
    val isCompactWidth = containerWidthDp < 600.dp
    val arrangement = if (isCompactWidth) {
        ShortNavigationBarArrangement.EqualWeight
    } else {
        ShortNavigationBarArrangement.Centered
    }
    val iconPosition = if (isCompactWidth) {
        NavigationItemIconPosition.Top
    } else {
        NavigationItemIconPosition.Start
    }

    ShortNavigationBar(
        modifier = modifier,
        arrangement = arrangement
    ) {
        ShortNavigationBarItem(
            selected = currentTab is HomeScreenKey,
            onClick = {
                onTabSelected(HomeScreenKey)
            },
            icon = {
                Icon(
                    home,
                    contentDescription = null
                )
            },
            iconPosition = iconPosition,
            label = { Text(stringResource(R.string.home)) }
        )
        ShortNavigationBarItem(
            selected = currentTab is SearchScreenKey,
            onClick = {
                onTabSelected(SearchScreenKey)
            },
            icon = {
                Icon(
                    search,
                    contentDescription = null
                )
            },
            iconPosition = iconPosition,
            label = { Text(stringResource(R.string.search)) }
        )
    }
}


@Composable
fun TabletNavigationRail(
    currentTab: NavKey?,
    onTabSelected: (NavKey) -> Unit
) {
    NavigationRail(
        modifier = Modifier
            .width(120.dp)
            .padding(vertical = 24.dp),
        containerColor = MaterialTheme
            .colorScheme.surfaceContainerHigh
    ) {
        NavigationRailItem(
            selected = currentTab is HomeScreenKey,
            onClick = { onTabSelected(HomeScreenKey) },
            icon = {
                Icon(
                    home,
                    contentDescription = stringResource(R.string.home),
                    modifier = Modifier
                        .size(34.dp)
                )
            },
            label = {
                Text(
                    stringResource(R.string.home),
                    style = MaterialTheme
                        .typography.titleMedium
                )
            },
            alwaysShowLabel = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .padding(
                    horizontal = 10.dp, vertical = 6.dp
                )
        )
        NavigationRailItem(
            selected = currentTab is SearchScreenKey,
            onClick = { onTabSelected(SearchScreenKey) },
            icon = {
                Icon(
                    search,
                    contentDescription = stringResource(R.string.search),
                    modifier = Modifier
                        .size(34.dp)
                )
            },
            label = {
                Text(
                    stringResource(R.string.search),
                    style = MaterialTheme
                        .typography.titleMedium
                )
            },
            alwaysShowLabel = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .padding(
                    horizontal = 10.dp, vertical = 6.dp
                )
        )
    }
}
